#!/usr/bin/env bash
# 실험 5: 결제하는 도중에 앱 서버 2대 중 1대를 강제로 끄고, 결제 서버의 기록과 우리 DB의 예매를 맞춰본다.
# 사용: ./load/pay.sh
#       USERS=100 RUNS=1 ./load/pay.sh
set -euo pipefail
cd "$(dirname "$0")/.."

USERS=${USERS:-300}
RUNS=${RUNS:-3}
export ORDER_HOLD_SECONDS=30 # 실험을 빨리 끝내려고 좌석을 잡아두는 시간을 줄인다

source load/common.sh

fake_pg() { # 결제 서버의 기록을 읽거나(GET) 지운다(DELETE)
  dc exec -T fake-pg bash -c "exec 3<>/dev/tcp/localhost/9090
    printf '$1 /charges HTTP/1.0\r\n\r\n' >&3; sed '1,/^\r*\$/d' <&3" </dev/null
}

start_servers() {
  quiet dc up -d --wait --force-recreate --scale app=2 app
  quiet dc up -d --wait --no-deps --force-recreate nginx
}

k6_pay() {
  dc --progress quiet run --rm -T --no-deps k6 run --quiet \
    -e FIRST_SEAT_ID="$1" -e USERS="$USERS" /load/pay.js </dev/null 2>"$TMP/k6.log" \
    || { tail -20 "$TMP/k6.log" >&2; return 1; }
}

# $1이 kill이면 도중에 서버 1대를 끈다.
# 결과: "결제완료 포기 다시누름 결제됨 예매됨 돈만나감 여러번결제 결제없이예매 중복예매"
run_once() {
  local seats first victim result dup
  seats=$(create_seats "$USERS") || return 1
  read -r _ first <<< "$seats"
  fake_pg DELETE >/dev/null

  k6_pay "$first" > "$TMP/result" &
  local k6_pid=$!
  if [ "$1" = kill ]; then
    sleep 7 # 결제가 한창일 때
    victim=$(dc ps -q app | head -1)
    docker kill "$victim" >/dev/null
  fi
  wait "$k6_pid" || return 1
  if [ "$1" = warmup ]; then return 0; fi
  result=$(cat "$TMP/result")

  sleep 45 # 남은 주문이 복구되거나 만료될 때까지 기다린다

  fake_pg GET | sort > "$TMP/charges"
  sql -c "SELECT id FROM orders WHERE status = 'CONFIRMED' AND seat_id >= $first" | sort > "$TMP/confirmed"
  dup=$(sql -c "SELECT count(*) - count(DISTINCT seat_id) FROM reservation WHERE seat_id >= $first")
  echo "$result $(awk '
    FNR == NR { confirmed[$1] = 1; c++; next }
    NF == 2   { p++; if (!($1 in confirmed)) lost++; else matched++; if ($2 > 1) twice++ }
    END       { print p + 0, c + 0, lost + 0, twice + 0, c - matched }' "$TMP/confirmed" "$TMP/charges") $dup"
}

prepare
quiet dc up -d --wait fake-pg
echo
echo "이용자 ${USERS}명, 좌석 ${USERS}개, 앱 서버 2대 중 1대를 결제 도중 강제 종료"
echo
echo "| 결제 방식 | 회차 | 완료 화면을 본 사람 | 포기한 사람 | 다시 누른 횟수 | 돈이 나간 주문 | 예매된 주문 | 돈만 나가고 예매 없음 | 두 번 이상 결제됨 | 돈 안 내고 예매됨 | 중복 예매 |"
echo "|---|---|---|---|---|---|---|---|---|---|---|"
for flow in naive safe; do
  export PAYMENT_FLOW=$flow
  for run in $(seq "$RUNS"); do
    log "${flow} ${run}회차 준비 중..."
    start_servers
    (set -e; run_once warmup) >/dev/null # 막 뜬 서버가 느려서 생기는 시간 초과를 줄인다
    result=$(set -e; run_once kill)
    read -r paid gave_up retried charged confirmed lost twice unpaid dup <<< "$result"
    echo "| $flow | $run | $paid | $gave_up | $retried | $charged | $confirmed | $lost | $twice | $unpaid | $dup |"
  done
done
