// 모든 좌석에 요청을 2건씩 보낸다. 좌석마다 정확히 1건은 성공(201), 1건은 이미 팔림(409)이어야 한다.
import http from 'k6/http';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://nginx';
const FIRST_SEAT_ID = Number(__ENV.FIRST_SEAT_ID);
const SEATS = Number(__ENV.SEATS);

const reserved = new Counter('reserved');
const soldOut = new Counter('sold_out');
const unexpected = new Counter('unexpected');

export const options = {
  scenarios: {
    reserve: {
      executor: 'shared-iterations',
      vus: Number(__ENV.VUS || 100),
      iterations: SEATS * 2,
      maxDuration: '5m',
    },
  },
};

export default function () {
  const i = exec.scenario.iterationInTest;
  // 이어지는 두 요청이 같은 좌석을 노리므로 서로 다른 서버에서 부딪힐 수 있다.
  const body = JSON.stringify({ seatId: FIRST_SEAT_ID + Math.floor(i / 2), userId: i + 1 });
  const res = http.post(`${BASE_URL}/reservations`, body, {
    headers: { 'Content-Type': 'application/json' },
  });

  if (res.status === 201) reserved.add(1);
  else if (res.status === 409) soldOut.add(1);
  else unexpected.add(1);
}

// run.sh가 읽을 한 줄: 처리량 평균(ms) p95(ms) 201 409 그 외
export function handleSummary(data) {
  const count = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
  const duration = data.metrics.http_req_duration.values;
  const throughput = count('http_reqs') / (data.state.testRunDurationMs / 1000);
  return {
    stdout: [
      throughput.toFixed(0),
      duration.avg.toFixed(1),
      duration['p(95)'].toFixed(1),
      count('reserved'),
      count('sold_out'),
      count('unexpected'),
    ].join(' ') + '\n',
  };
}
