// 예매가 열리는 순간 모두가 한꺼번에 들어온다.
// 한 사람은 (대기열) → 좌석 조회 → 빈 좌석 예매를 하고, 남이 먼저 가져갔으면 다시 조회한다.
import http from 'k6/http';
import { sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://nginx';
const CONCERT_ID = __ENV.CONCERT_ID;
const USERS = Number(__ENV.USERS);
const QUEUE = __ENV.QUEUE === 'true';
const TIMEOUT = '5s'; // 이용자가 응답을 기다려주는 시간

const booked = new Counter('booked');
const soldOut = new Counter('sold_out');
const gaveUp = new Counter('gave_up');
const requestMs = new Trend('request_ms'); // 좌석 조회와 예매의 응답 시간
const waitMs = new Trend('wait_ms'); // 줄을 선 시간

export const options = {
  scenarios: {
    rush: { executor: 'per-vu-iterations', vus: USERS, iterations: 1, maxDuration: '5m' },
  },
};

export default function () {
  const headers = { 'Content-Type': 'application/json' };
  if (QUEUE) {
    const token = waitInLine();
    if (!token) {
      gaveUp.add(1);
      return;
    }
    headers['X-Queue-Token'] = token;
  }

  const result = reserveAnySeat(headers);
  if (result === 'booked') booked.add(1);
  else if (result === 'sold_out') soldOut.add(1);
  else gaveUp.add(1);

  // 못 사고 나가는 사람은 자리를 비워준다. 예매에 성공하면 서버가 비운다.
  if (QUEUE && result !== 'booked') {
    http.del(`${BASE_URL}/queue/tokens/${headers['X-Queue-Token']}`, null, { timeout: TIMEOUT });
  }
}

function waitInLine() {
  const start = Date.now();
  let res = http.post(`${BASE_URL}/queue/tokens`, null, { timeout: TIMEOUT });
  if (res.status !== 201) return null;
  let queue = res.json();
  let failures = 0;
  while (!queue.admitted) {
    sleep(queue.retryAfterMs / 1000);
    res = http.get(`${BASE_URL}/queue/tokens/${queue.token}`, { timeout: TIMEOUT });
    if (res.status === 200) {
      queue = res.json();
      failures = 0;
    } else if (++failures === 3) {
      return null;
    }
  }
  waitMs.add(Date.now() - start);
  return queue.token;
}

function reserveAnySeat(headers) {
  while (true) {
    let res = http.get(`${BASE_URL}/concerts/${CONCERT_ID}/seats`, { headers, timeout: TIMEOUT });
    requestMs.add(res.timings.duration);
    if (res.status !== 200) return 'gave_up';

    const seats = res.json().filter((seat) => seat.status === 'AVAILABLE');
    if (seats.length === 0) return 'sold_out';

    const seat = seats[Math.floor(Math.random() * seats.length)];
    res = http.post(`${BASE_URL}/reservations`, JSON.stringify({ seatId: seat.id, userId: __VU }), { headers, timeout: TIMEOUT });
    requestMs.add(res.timings.duration);
    if (res.status === 201) return 'booked';
    if (res.status !== 409) return 'gave_up';
  }
}

// rush.sh가 읽을 한 줄: 걸린시간(초) 예매 매진 포기 응답평균(ms) 응답p95(ms) 대기p95(초)
export function handleSummary(data) {
  const count = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
  const trend = (name, key) => (data.metrics[name] ? data.metrics[name].values[key] : 0);
  return {
    stdout: [
      (data.state.testRunDurationMs / 1000).toFixed(1),
      count('booked'),
      count('sold_out'),
      count('gave_up'),
      trend('request_ms', 'avg').toFixed(0),
      trend('request_ms', 'p(95)').toFixed(0),
      (trend('wait_ms', 'p(95)') / 1000).toFixed(1),
    ].join(' ') + '\n',
  };
}
