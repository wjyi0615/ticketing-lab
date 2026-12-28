# ticketing-lab

같은 좌석에 여러 명이 동시에 몰릴 때 예매가 정확한지, 직접 깨뜨리고 고치면서 확인하는 백엔드 실험입니다.

> 진행 중: 실험 2 (락 방식 비교)

## 실행

Docker와 JDK 21이 필요합니다.

```bash
docker compose up -d --wait   # PostgreSQL (localhost:5433)
./gradlew bootRun             # http://localhost:8080
```

## API

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/concerts` | 공연 목록 |
| GET | `/concerts/{concertId}/seats` | 좌석 목록 |
| POST | `/reservations` | 좌석 예매. 이미 예매된 좌석이면 409 |

```bash
curl localhost:8080/concerts
curl -i -X POST localhost:8080/reservations \
  -H 'Content-Type: application/json' \
  -d '{"seatId": 1, "userId": 42}'
```

## 동시성 테스트

```bash
./gradlew test
```

같은 좌석에 100명이 동시에 요청하고 예매가 1건인지 확인합니다.
락이 없던 실험 1에서는 실패했고, 비관적 락을 적용한 뒤로는 통과해야 합니다.

## 실험

| | 질문 | 상태 |
|---|---|---|
| 1 | [락이 없으면 몇 명에게 중복으로 팔리나?](docs/experiments/01-no-lock.md) | 완료: 커넥션 풀 크기만큼 중복 |
| 2 | 비관적 락, 낙관적 락, 조건부 UPDATE 중 뭐가 나은가? | 진행 중 |
| 3 | 서버를 1대에서 3대로 늘리면 3배 빨라지나? | 예정 |
| 4 | 대기열을 넣으면 DB가 버티나? | 예정 |
| 5 | 결제 직후 서버를 죽이면 데이터가 맞나? | 예정 |

## 범위 밖

로그인은 다루지 않아 `userId`를 요청으로 받습니다. 실제 결제 연동도 하지 않습니다.
