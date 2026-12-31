#!/usr/bin/env bash
# 실험 4: 예매가 열리는 순간 이용자가 한꺼번에 몰릴 때, 대기열이 없을 때와 있을 때를 비교한다.
# 사용: ./load/rush.sh
#       USERS=1000 SEATS=500 RUNS=1 MAX_ACTIVE=20 SERVERS=3 ./load/rush.sh
set -euo pipefail
cd "$(dirname "$0")/.."

USERS=${USERS:-3000}
SEATS=${SEATS:-1000}
RUNS=${RUNS:-3}
WARMUP=${WARMUP:-4}
SERVERS=${SERVERS:-1}
export QUEUE_MAX_ACTIVE=${MAX_ACTIVE:-50}

source load/common.sh

# 결과: "걸린시간 예매 매진 포기 응답평균 응답p95 대기p95 DB예매 중복예매 커넥션상태"
run_once() {
  local seats concert first result rows
  seats=$(create_seats "$SEATS") || return 1
  read -r concert first <<< "$seats"
  dc exec -T redis redis-cli DEL queue:waiting queue:active queue:seen queue:seq >/dev/null </dev/null

  watch_db > "$TMP/db" &
  result=$(dc --progress quiet run --rm -T --no-deps k6 run --quiet \
    -e CONCERT_ID="$concert" -e USERS="$USERS" -e QUEUE="$QUEUE_ENABLED" /load/rush.js </dev/null 2>"$TMP/k6.log") \
    || { tail -20 "$TMP/k6.log" >&2; return 1; } # 이용자가 포기할 때마다 나오는 경고는 숨기고, k6가 실패했을 때만 보여준다
  stop_watch_db; wait

  sleep 10 # 이용자가 포기한 요청도 서버에는 남아 있을 수 있어 다 처리될 때까지 기다린다
  rows=$(sql -F ' ' -c "SELECT count(*), count(*) - count(DISTINCT seat_id) FROM reservation WHERE seat_id >= $first")
  echo "$result $rows $(top_db_states)"
}

prepare
echo
echo "이용자 ${USERS}명, 좌석 ${SEATS}개, 앱 서버 ${SERVERS}대, 정원 ${QUEUE_MAX_ACTIVE}명"
echo
echo "| 대기열 | 회차 | 걸린 시간(초) | 예매 | 매진 확인 | 포기 | 응답 평균(ms) | 응답 p95(ms) | 줄 선 시간 p95(초) | 실패로 봤지만 예매됨 | 중복 예매 | DB 커넥션 상태 |"
echo "|---|---|---|---|---|---|---|---|---|---|---|---|"
for mode in 없음 있음; do
  log "대기열 ${mode} 준비 중..."
  if [ "$mode" = 있음 ]; then export QUEUE_ENABLED=true; else export QUEUE_ENABLED=false; fi
  quiet dc up -d --wait --force-recreate --scale app="$SERVERS" app
  quiet dc up -d --wait --no-deps --force-recreate nginx

  for _ in $(seq "$WARMUP"); do (set -e; run_once) >/dev/null; done

  for run in $(seq "$RUNS"); do
    result=$(set -e; run_once)
    read -r seconds booked sold gave_up avg p95 wait_p95 rows dup db_state <<< "$result"
    echo "| $mode | $run | $seconds | $booked | $sold | $gave_up | $avg | $p95 | $wait_p95 | $((rows - booked)) | $dup | $db_state |"
  done
done
