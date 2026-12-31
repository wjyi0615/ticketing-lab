# load 폴더의 스크립트가 함께 쓰는 함수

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
  sql -c "DELETE FROM notification WHERE order_id IN (SELECT o.id FROM orders o JOIN seat s ON s.id = o.seat_id JOIN concert c ON c.id = s.concert_id WHERE c.title = '부하 테스트')" \
      -c "DELETE FROM reservation WHERE seat_id IN (SELECT s.id FROM seat s JOIN concert c ON c.id = s.concert_id WHERE c.title = '부하 테스트')" \
      -c "DELETE FROM orders WHERE seat_id IN (SELECT s.id FROM seat s JOIN concert c ON c.id = s.concert_id WHERE c.title = '부하 테스트')" \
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
  dc rm -sf app nginx fake-pg fake-notify >/dev/null 2>&1 || true
}

# 앱을 빌드하고 DB와 Redis를 준비한다. 끝나거나 중단되면 정리한다.
prepare() {
  log "앱 빌드 중..."
  quiet ./gradlew bootJar
  quiet dc build app
  quiet dc up -d --wait postgres redis
  TMP=$(mktemp -d)
  trap finish EXIT
  sql -c "SET client_min_messages = warning" -f - < src/main/resources/schema.sql
}

# 부하 테스트용 공연과 좌석을 새로 만든다. 결과: "공연ID 첫좌석ID"
create_seats() {
  delete_load_data || return 1
  sql -F ' ' -c "
    WITH c AS (INSERT INTO concert (title, starts_at) VALUES ('부하 테스트', now()) RETURNING id),
         s AS (INSERT INTO seat (concert_id, seat_number, status)
               SELECT c.id, 'L-' || n, 'AVAILABLE' FROM c, generate_series(1, $1) n RETURNING id, concert_id)
    SELECT concert_id, min(id) FROM s GROUP BY concert_id" || return 1
  sql -c "VACUUM ANALYZE seat" -c "VACUUM ANALYZE reservation"
}

# 기록한 DB 커넥션 상태에서 많은 순서로 3개를 뽑는다.
top_db_states() {
  sort "$TMP/db" | uniq -c | sort -rn | awk '{ n[NR] = $1; k[NR] = $2; t += $1 }
    END { for (i = 1; i <= NR && i <= 3; i++) printf "%s%s_%.0f%%", (i > 1 ? "," : ""), k[i], n[i] * 100 / t }'
}
