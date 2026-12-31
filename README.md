# ticketing-lab

[![test](https://github.com/wjyi0615/ticketing-lab/actions/workflows/test.yml/badge.svg)](https://github.com/wjyi0615/ticketing-lab/actions/workflows/test.yml)

같은 좌석에 여러 명이 동시에 몰릴 때 예매가 정확한지, 직접 깨뜨리고 고치면서 확인하는 백엔드 실험입니다.

## 실행

Docker와 JDK 21이 필요합니다.

```bash
docker compose up -d --wait   # PostgreSQL (localhost:5433), Redis (localhost:6380)
./gradlew bootRun             # http://localhost:8080
```

## API

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/concerts` | 공연 목록 |
| GET | `/concerts/{concertId}/seats` | 좌석 목록 |
| POST | `/reservations` | 좌석 예매. 이미 예매된 좌석이면 409 |
| POST | `/orders` | 좌석을 잡음. 5분 안에 결제하지 않으면 풀림 |
| POST | `/orders/{orderId}/payment` | 결제하고 예매 확정. 여러 번 보내도 한 번만 결제됨 |
| GET | `/orders/{orderId}` | 주문 상태 |
| POST | `/queue/tokens` | 줄 서기. 번호표와 순번을 받음 |
| GET | `/queue/tokens/{token}` | 순번 확인. 차례가 되면 입장 |
| DELETE | `/queue/tokens/{token}` | 줄이나 입장 상태에서 나가기 |

`/queue`는 `queue.enabled=true`일 때만 있습니다. 이때 좌석 조회와 예매에는 입장한 번호표(`X-Queue-Token` 헤더)가 필요하고, 없으면 403입니다.

```bash
curl localhost:8080/concerts
curl -i -X POST localhost:8080/reservations \
  -H 'Content-Type: application/json' \
  -d '{"seatId": 1, "userId": 42}'
```

## 테스트

```bash
./gradlew test            # 같은 좌석에 100명이 동시에 요청해도 예매가 1건인지 방식별로 확인
./gradlew lockBenchmark   # 방식별 중복 예매, 처리량, 응답 시간 비교
./load/run.sh             # 앱 서버 1~3대에 k6로 부하를 주고 비교 (모두 Docker로 실행)
./load/rush.sh            # 이용자 3,000명이 한꺼번에 몰릴 때 대기열이 없을 때와 있을 때 비교
./load/pay.sh             # 결제 도중 서버를 강제로 끄고 결제 기록과 예매를 비교
./load/notify.sh          # 결제 도중 서버를 강제로 끄고, 예매됐는데 모르는 이용자가 남는지 확인
```

예매 방식은 `application.yml`의 `reservation.strategy`에서 고릅니다.

| 값 | 방식 |
|---|---|
| `no-lock` | 락 없음 (중복 예매 발생, 비교용) |
| `pessimistic` | 비관적 락 |
| `optimistic` | 낙관적 락 |
| `conditional-update` | 조건부 UPDATE |

## 실험

| | 질문 | 상태 |
|---|---|---|
| 1 | [락이 없으면 몇 명에게 중복으로 팔리나?](docs/experiments/01-no-lock.md) | 완료: 커넥션 풀 크기만큼 중복 |
| 2 | [비관적 락, 낙관적 락, 조건부 UPDATE 중 뭐가 나은가?](docs/experiments/02-lock-comparison.md) | 완료: 낙관적 락 선택 |
| 3 | [서버를 1대에서 3대로 늘리면 3배 빨라지나?](docs/experiments/03-scale-out.md) | 완료: 3대면 1.9배, 중복 예매 0건 |
| 4 | [이용자가 한꺼번에 몰리면 대기열이 도움이 되나?](docs/experiments/04-waiting-queue.md) | 완료: 포기 89% → 1% |
| 5 | [결제 도중에 서버를 죽이면 데이터가 맞나?](docs/experiments/05-payment-crash.md) | 완료: 돈만 나간 주문 10건, 중복 결제 93건 → 모두 0건 |
| 6 | [예매됐는데 이용자가 모르는 경우를 없앨 수 있나?](docs/experiments/06-lost-response.md) | 완료: 예매된 줄 모르는 이용자 113명 → 0명 |

예상이 틀렸거나 막혔던 일은 [시행착오](docs/troubleshooting.md)에 모았습니다.

## 범위 밖

로그인은 다루지 않아 `userId`를 요청으로 받습니다. 실제 결제 연동도 하지 않고 가짜 결제 서버(`fake-pg`)를 씁니다. 알림도 가짜 서버(`fake-notify`)로 보냅니다.
