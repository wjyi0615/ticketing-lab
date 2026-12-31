#!/usr/bin/env bash
# 실험 6: 결제 도중 서버를 강제로 껐을 때, 예매됐는데 그 사실을 모르는 이용자가 남는지 주문별로 확인한다.
# 사용: ./load/notify.sh
#       RUNS=1 ./load/notify.sh
set -euo pipefail
cd "$(dirname "$0")/.."

USERS=${USERS:-300}
RUNS=${RUNS:-5}
SPREAD=${SPREAD:-5} # 실험 5(10초)보다 몰리게 해서, 서버가 죽는 순간 결제 중인 사람을 늘린다
CLOSE_EVERY=${CLOSE_EVERY:-20} # 20명 중 1명은 결제를 누르고 응답을 받기 전에 창을 닫는다
export ORDER_HOLD_SECONDS=30 PAYMENT_FLOW=safe

source load/common.sh

fake() { # 가짜 서버의 기록을 읽거나(GET) 지운다(DELETE). 사용: fake GET pg 9090 /charges
  dc exec -T "fake-$2" bash -c "exec 3<>/dev/tcp/localhost/$3
    printf '$1 $4 HTTP/1.0\r\n\r\n' >&3; sed '1,/^\r*\$/d' <&3" </dev/null
}
charges() { fake "$1" pg 9090 /charges; }
notifications() { fake "$1" notify 9091 /notifications; }

start_servers() {
  quiet dc up -d --wait --force-recreate --scale app=2 app
  quiet dc up -d --wait --no-deps --force-recreate nginx
}

k6_pay() {
  dc --progress quiet run --rm -T --no-deps k6 run --quiet --log-format raw \
    -e FIRST_SEAT_ID="$1" -e USERS="$USERS" -e SPREAD="$SPREAD" -e CLOSE_EVERY="$CLOSE_EVERY" /load/pay.js </dev/null 2>"$TMP/k6.log" \
    || { tail -20 "$TMP/k6.log" >&2; return 1; }
}

# $1이 kill이면 3분의 1이 결제됐을 때 서버 1대를 끈다.
# 결과: "완료화면 포기 다시누름 결제됨 예매됨 여러번결제 알림받음 중복전송 화면못봄 모름 잘못안내"
run_once() {
  local seats first victim result
  seats=$(create_seats "$USERS") || return 1
  read -r _ first <<< "$seats"
  charges DELETE >/dev/null
  notifications DELETE >/dev/null
  victim=$(dc ps -q app | head -1)

  k6_pay "$first" > "$TMP/result" &
  local k6_pid=$!
  if [ "$1" = kill ]; then
    while [ "$(charges GET | wc -l)" -lt $((USERS / 3)) ]; do
      kill -0 "$k6_pid" 2>/dev/null || { log "결제가 모자라 서버를 끄지 못했다"; return 1; }
    done
    docker kill "$victim" >/dev/null
  fi
  wait "$k6_pid" || return 1
  if [ "$1" = warmup ]; then return 0; fi
  result=$(cat "$TMP/result")

  sleep 45 # 남은 주문이 복구되거나 만료되고 알림이 나갈 때까지 기다린다

  charges GET > "$TMP/charges"
  notifications GET > "$TMP/notified"
  sed -n 's/^SEEN //p' "$TMP/k6.log" > "$TMP/seen"
  sql -c "SELECT id FROM orders WHERE status = 'CONFIRMED' AND seat_id >= $first" > "$TMP/confirmed"
  echo "$result $(awk '
    FILENAME ~ /charges$/  { p++; paid[$1] = 1; if ($2 > 1) twice++; next }
    FILENAME ~ /notified$/ { n++; told[$1] = 1; if ($2 > 1) resent++; next }
    FILENAME ~ /seen$/     { seen[$1] = 1; next }
    { c++; ok[$1] = 1
      if (!($1 in seen)) { unseen++; if (!($1 in told)) unknown++ } }
    END { for (id in seen) if (!(id in ok)) wrong++
          for (id in told) if (!(id in ok)) wrong++
          for (id in paid) if (!(id in ok)) wrong++
          for (id in ok) if (!(id in paid)) wrong++
          print p + 0, c + 0, twice + 0, n + 0, resent + 0, unseen + 0, unknown + 0, wrong + 0 }' \
    "$TMP/charges" "$TMP/notified" "$TMP/seen" "$TMP/confirmed")"
}

prepare
quiet dc up -d --wait fake-pg fake-notify
echo
echo "이용자 ${USERS}명, 앱 서버 2대 중 1대를 결제 도중 강제 종료, ${SPREAD}초에 걸쳐 결제, ${CLOSE_EVERY}명 중 1명은 응답 전에 창을 닫음"
echo
echo "| 방식 | 회차 | 완료 화면을 본 사람 | 포기한 사람 | 다시 누른 횟수 | 돈이 나간 주문 | 예매된 주문 | 두 번 이상 결제됨 | 알림 받은 주문 | 두 번 이상 보낸 알림 | 예매됐는데 화면을 못 봄 | 화면도 알림도 못 받음 | 기록이 어긋난 주문 |"
echo "|---|---|---|---|---|---|---|---|---|---|---|---|---|"
for mode in 그대로 재시도 재시도+알림; do
  export PAYMENT_RETRY=off NOTIFICATION_ENABLED=false
  case $mode in 재시도*) PAYMENT_RETRY=on ;; esac
  case $mode in *알림) NOTIFICATION_ENABLED=true ;; esac
  for run in $(seq "$RUNS"); do
    log "${mode} ${run}회차 준비 중..."
    start_servers
    (set -e; run_once warmup) >/dev/null
    result=$(set -e; run_once kill)
    echo "| $mode | $run | ${result// / | } |"
  done
done
