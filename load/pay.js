// 이용자마다 좌석을 하나씩 잡고 결제한다. 실패하면 절반은 그냥 나가고, 절반은 될 때까지 다시 누른다.
// 열 명 중 한 명은 결제 버튼을 두 번 연달아 누른다.
import http from 'k6/http';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://nginx';
const FIRST_SEAT_ID = Number(__ENV.FIRST_SEAT_ID);
const USERS = Number(__ENV.USERS);
const SPREAD = Number(__ENV.SPREAD || 10); // 결제하는 시점을 이 시간(초)에 걸쳐 흩는다
const CLOSE_EVERY = Number(__ENV.CLOSE_EVERY || 0); // 이 수마다 한 명은 결제를 누르고 응답을 받기 전에 창을 닫는다. 0이면 없음

const params = { headers: { 'Content-Type': 'application/json' }, timeout: '5s' };
const paid = new Counter('paid');
const gaveUp = new Counter('gave_up');
const retried = new Counter('retried');

export const options = {
  scenarios: {
    pay: { executor: 'per-vu-iterations', vus: USERS, iterations: 1, maxDuration: '3m' },
  },
};

export default function () {
  const user = __VU;
  const order = holdSeat(FIRST_SEAT_ID + user - 1, user);
  if (!order) {
    gaveUp.add(1);
    return;
  }
  sleep(Math.random() * SPREAD);

  const url = `${BASE_URL}/orders/${order.orderId}/payment`;
  if (CLOSE_EVERY && user % CLOSE_EVERY === 1) {
    http.post(url, null, { ...params, timeout: '200ms' });
    gaveUp.add(1);
    return;
  }
  let ok;
  if (user % 10 === 0) {
    const both = http.batch([['POST', url, null, params], ['POST', url, null, params]]);
    ok = both[0].status === 200 || both[1].status === 200;
  } else {
    ok = http.post(url, null, params).status === 200;
  }

  for (let i = 0; !ok && user % 2 === 0 && i < 10; i++) {
    retried.add(1);
    sleep(1);
    ok = http.post(url, null, params).status === 200;
  }
  if (ok) {
    paid.add(1);
    console.log(`SEEN ${order.orderId}`); // 완료 화면을 본 주문. notify.sh가 읽는다
  } else {
    gaveUp.add(1);
  }
}

function holdSeat(seatId, userId) {
  const res = http.post(`${BASE_URL}/orders`, JSON.stringify({ seatId, userId }), params);
  return res.status === 201 ? res.json() : null;
}

// pay.sh가 읽을 한 줄: 결제완료를 본 사람, 포기한 사람, 다시 누른 횟수
export function handleSummary(data) {
  const count = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
  return { stdout: [count('paid'), count('gave_up'), count('retried')].join(' ') + '\n' };
}
