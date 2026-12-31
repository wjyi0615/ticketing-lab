#!/usr/bin/env bash
# 실험 3: 앱 서버 수를 바꿔가며 같은 부하를 준다.
# 사용: ./load/run.sh          (서버 1대, 2대, 3대를 3번씩)
#       SERVERS="1 3" RUNS=5 SEATS=10000 VUS=50 WARMUP=2 ./load/run.sh
set -euo pipefail
cd "$(dirname "$0")/.."

SERVERS=${SERVERS:-"1 2 3"}
RUNS=${RUNS:-3}
SEATS=${SEATS:-30000}
WARMUP=${WARMUP:-3} # 서버 1대당 워밍업 횟수
VUS=${VUS:-100}

source load/common.sh

# 좌석을 새로 만들고 부하를 한 번 준다. 결과: "처리량 평균 p95 201 409 그외 중복예매 앱CPU DB_CPU 커넥션상태"
run_once() {
  local seats first result duplicates app0 app1 db0 db1
  seats=$(create_seats "$SEATS") || return 1
  read -r _ first <<< "$seats"

  app0=$(cpu_usec app); db0=$(cpu_usec postgres)
  watch_db > "$TMP/db" &
  result=$(dc --progress quiet run --rm -T --no-deps k6 run --quiet \
    -e FIRST_SEAT_ID="$first" -e SEATS="$SEATS" -e VUS="$VUS" /load/reserve.js </dev/null)
  stop_watch_db; wait
  app1=$(cpu_usec app); db1=$(cpu_usec postgres)
  duplicates=$(sql -c "SELECT count(*) - count(DISTINCT seat_id) FROM reservation WHERE seat_id >= $first")
  # CPU 1.0은 코어 1개를 계속 쓴 것. 요청 수 ÷ 처리량 = 걸린 시간
  echo "$result $duplicates $(echo "$result" | awk -v a=$((app1 - app0)) -v d=$((db1 - db0)) -v n=$((SEATS * 2)) \
    '{ sec = n / $1; printf "%.2f %.2f", a / 1000000 / sec, d / 1000000 / sec }') $(top_db_states)"
}

prepare

echo
echo "Docker가 쓸 수 있는 CPU: $(docker info --format '{{.NCPU}}')개"
echo
echo "| 서버 | 회차 | 처리량(건/초) | 평균(ms) | p95(ms) | 성공(201) | 이미 팔림(409) | 그 외 | 중복 예매 | 앱 CPU 합계 | DB CPU | DB 커넥션 상태 |"
echo "|---|---|---|---|---|---|---|---|---|---|---|---|"
for n in $SERVERS; do
  log "서버 ${n}대 준비 중..."
  quiet dc up -d --wait --scale app="$n" app
  quiet dc up -d --wait --no-deps --force-recreate nginx

  # 막 뜬 서버는 느리므로 여러 번 돌려 워밍업하고 버린다. 서버가 많을수록 요청이 나뉘어 그만큼 더 돌린다.
  for _ in $(seq $((n * WARMUP))); do (set -e; run_once) >/dev/null; done

  for run in $(seq "$RUNS"); do
    result=$(set -e; run_once)
    read -r rps avg p95 ok sold other dup app_cpu db_cpu db_state <<< "$result"
    echo "| ${n}대 | $run | $rps | $avg | $p95 | $ok | $sold | $other | $dup | $app_cpu | $db_cpu | $db_state |"
    if [ "$other" != 0 ]; then log "예상 못 한 응답이 ${other}건 있어 멈춥니다. 앱 로그 끝부분:"; dc logs --tail 30 app >&2; exit 1; fi
  done
done
