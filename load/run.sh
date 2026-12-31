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

# 컨테이너들이 지금까지 쓴 CPU 시간의 합(마이크로초). 앞뒤로 재서 빼면 평균 사용량이 나온다.
cpu_usec() {
  local id total=0 used
  for id in $(dc ps -q "$1"); do
    # 앞은 cgroup v2(OrbStack 등), 뒤는 v1
    used=$(docker exec "$id" sh -c 'if [ -f /sys/fs/cgroup/cpu.stat ]; then
        while read -r key value; do [ "$key" = usage_usec ] && echo "$value"; done < /sys/fs/cgroup/cpu.stat
      else echo $(($(cat /sys/fs/cgroup/cpuacct/cpuacct.usage) / 1000)); fi; true')
    total=$((total + used))
  done
  echo "$total"
}

# 부하를 주는 동안 앱의 DB 커넥션이 무엇을 하는지 0.3초마다 기록한다.
#   쉬는중: 쓰이지 않음, 앱대기: 트랜잭션을 열고 앱의 다음 쿼리를 기다림, 실행: 쿼리 실행 중, 그 외: PostgreSQL 대기 이벤트
watch_db() {
  dc exec -T postgres sh -c 'rm -f /tmp/stop; while [ ! -e /tmp/stop ]; do
    psql -U ticketing -d ticketing -qtA -c "SELECT CASE state
        WHEN \$\$idle\$\$ THEN \$\$쉬는중\$\$ WHEN \$\$active\$\$ THEN coalesce(wait_event, \$\$실행\$\$) ELSE \$\$앱대기\$\$ END
      FROM pg_stat_activity WHERE application_name = \$\$PostgreSQL JDBC Driver\$\$"
    sleep 0.3; done' </dev/null
}
stop_watch_db() { dc exec -T postgres touch /tmp/stop </dev/null; }

finish() {
  log "정리 중..."
  stop_watch_db || true
  rm -rf "$TMP"
  delete_load_data || true
  dc rm -sf app nginx >/dev/null 2>&1 || true
}

# 좌석을 새로 만들고 부하를 한 번 준다. 결과: "처리량 평균 p95 201 409 그외 중복예매 앱CPU DB_CPU 커넥션상태"
run_once() {
  local first result duplicates app0 app1 db0 db1
  delete_load_data
  first=$(sql -c "
    WITH c AS (INSERT INTO concert (title, starts_at) VALUES ('부하 테스트', now()) RETURNING id),
         s AS (INSERT INTO seat (concert_id, seat_number, status)
               SELECT c.id, 'L-' || n, 'AVAILABLE' FROM c, generate_series(1, $SEATS) n RETURNING id)
    SELECT min(id) FROM s")
  sql -c "VACUUM ANALYZE seat" -c "VACUUM ANALYZE reservation"

  app0=$(cpu_usec app); db0=$(cpu_usec postgres)
  watch_db > "$TMP/db" &
  result=$(dc --progress quiet run --rm -T --no-deps k6 run --quiet \
    -e FIRST_SEAT_ID="$first" -e SEATS="$SEATS" -e VUS="$VUS" /load/reserve.js </dev/null)
  stop_watch_db; wait
  app1=$(cpu_usec app); db1=$(cpu_usec postgres)
  duplicates=$(sql -c "SELECT count(*) - count(DISTINCT seat_id) FROM reservation WHERE seat_id >= $first")
  # CPU 1.0은 코어 1개를 계속 쓴 것. 요청 수 ÷ 처리량 = 걸린 시간
  echo "$result $duplicates $(echo "$result" | awk -v a=$((app1 - app0)) -v d=$((db1 - db0)) -v n=$((SEATS * 2)) \
    '{ sec = n / $1; printf "%.2f %.2f", a / 1000000 / sec, d / 1000000 / sec }') $(
    sort "$TMP/db" | uniq -c | sort -rn | awk '{ n[NR] = $1; k[NR] = $2; t += $1 }
      END { for (i = 1; i <= NR && i <= 3; i++) printf "%s%s_%.0f%%", (i > 1 ? "," : ""), k[i], n[i] * 100 / t }')"
}

log "앱 빌드 중..."
quiet ./gradlew bootJar
quiet dc build app
quiet dc up -d --wait postgres
TMP=$(mktemp -d)
trap finish EXIT
sql -c "SET client_min_messages = warning" -f - < src/main/resources/schema.sql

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
