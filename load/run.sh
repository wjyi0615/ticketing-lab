#!/usr/bin/env bash
# 실험 3: 앱 서버 수를 바꿔가며 같은 부하를 준다.
# 사용: ./load/run.sh          (서버 1대, 2대, 3대를 3번씩)
#       SERVERS="1 3" RUNS=5 SEATS=10000 VUS=50 ./load/run.sh
set -euo pipefail
cd "$(dirname "$0")/.."

SERVERS=${SERVERS:-"1 2 3"}
RUNS=${RUNS:-3}
SEATS=${SEATS:-10000}
VUS=${VUS:-100}

dc() { docker compose -f compose.yaml -f compose.load.yaml "$@"; }
sql() { dc exec -T postgres psql -U ticketing -d ticketing -qtA -v ON_ERROR_STOP=1 "$@"; }
log() { echo "$@" >&2; }

# 성공하면 조용히, 실패하면 출력을 보여주고 멈춘다.
quiet() {
  local output
  if ! output=$("$@" 2>&1); then
    log "$output"
    exit 1
  fi
}

delete_load_data() {
  sql -c "DELETE FROM reservation WHERE seat_id IN (SELECT s.id FROM seat s JOIN concert c ON c.id = s.concert_id WHERE c.title = '부하 테스트')" \
      -c "DELETE FROM seat WHERE concert_id IN (SELECT id FROM concert WHERE title = '부하 테스트')" \
      -c "DELETE FROM concert WHERE title = '부하 테스트'"
}

finish() {
  log "정리 중..."
  delete_load_data || true
  dc rm -sf app nginx >/dev/null 2>&1 || true
}

# 좌석을 새로 만들고 부하를 한 번 준다. 결과: "처리량 평균 p95 201 409 그외 중복예매"
run_once() {
  local first result duplicates
  delete_load_data
  first=$(sql -c "
    WITH c AS (INSERT INTO concert (title, starts_at) VALUES ('부하 테스트', now()) RETURNING id),
         s AS (INSERT INTO seat (concert_id, seat_number, status)
               SELECT c.id, 'L-' || n, 'AVAILABLE' FROM c, generate_series(1, $SEATS) n RETURNING id)
    SELECT min(id) FROM s")
  sql -c "VACUUM ANALYZE seat" -c "VACUUM ANALYZE reservation"

  result=$(dc --progress quiet run --rm -T --no-deps k6 run --quiet \
    -e FIRST_SEAT_ID="$first" -e SEATS="$SEATS" -e VUS="$VUS" /load/reserve.js </dev/null)
  duplicates=$(sql -c "SELECT count(*) - count(DISTINCT seat_id) FROM reservation WHERE seat_id >= $first")
  echo "$result $duplicates"
}

log "앱 빌드 중..."
quiet ./gradlew bootJar
quiet dc build app
quiet dc up -d --wait postgres
trap finish EXIT
sql -c "SET client_min_messages = warning" -f - < src/main/resources/schema.sql

echo
echo "| 서버 | 회차 | 처리량(건/초) | 평균(ms) | p95(ms) | 성공(201) | 이미 팔림(409) | 그 외 | 중복 예매 |"
echo "|---|---|---|---|---|---|---|---|---|"
for n in $SERVERS; do
  log "서버 ${n}대 준비 중..."
  quiet dc up -d --wait --scale app="$n" app
  quiet dc up -d --wait --no-deps --force-recreate nginx

  # 막 뜬 서버는 느리므로 몇 번 돌려 워밍업하고 버린다. 서버가 많을수록 요청이 나뉘어 더 돌린다.
  for _ in $(seq $((n + 1))); do (set -e; run_once) >/dev/null; done

  for run in $(seq "$RUNS"); do
    result=$(set -e; run_once)
    read -r rps avg p95 ok sold other dup <<< "$result"
    echo "| ${n}대 | $run | $rps | $avg | $p95 | $ok | $sold | $other | $dup |"
    if [ "$other" != 0 ]; then log "예상 못 한 응답이 ${other}건 있어 멈춥니다. 앱 로그 끝부분:"; dc logs --tail 30 app >&2; exit 1; fi
  done
done
