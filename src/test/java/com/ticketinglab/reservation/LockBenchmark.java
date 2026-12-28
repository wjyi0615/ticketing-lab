package com.ticketinglab.reservation;

import com.ticketinglab.reservation.strategy.ReservationStrategy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 실험 2: 방식별 성능 비교. ./gradlew lockBenchmark 로 실행한다.
 * 한 라운드는 100명의 동시 요청이고, 라운드마다 새 좌석을 쓴다.
 */
@Tag("benchmark")
@SpringBootTest
class LockBenchmark {

    private static final List<String> STRATEGIES =
            List.of("no-lock", "pessimistic", "optimistic", "conditional-update");
    private static final int USERS = 100;
    private static final int WARMUP_ROUNDS = 10;
    private static final int ROUNDS = 30;

    @Autowired
    Map<String, ReservationStrategy> strategies;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 방식별_비교() throws Exception {
        measure("한 좌석에 100명이 몰릴 때", 1);
        measure("100명이 서로 다른 좌석을 예매할 때", USERS);
    }

    private void measure(String title, int seatsPerRound) throws Exception {
        Map<String, Stats> stats = new LinkedHashMap<>();
        STRATEGIES.forEach(name -> stats.put(name, new Stats()));

        for (int round = -WARMUP_ROUNDS; round < ROUNDS; round++) {
            for (int i = 0; i < STRATEGIES.size(); i++) {
                // 먼저 실행한 방식이 불리하지 않도록 순서를 돌린다.
                String name = STRATEGIES.get(Math.floorMod(round + i, STRATEGIES.size()));
                playRound(name, seatsPerRound, round >= 0 ? stats.get(name) : new Stats());
            }
        }

        System.out.printf("%n### %s (라운드 %d회, 커넥션 풀은 application.yml 기준)%n%n", title, ROUNDS);
        System.out.println("| 방식 | 중복 예매 | 처리량(건/초) | 평균(ms) | p95(ms) |");
        System.out.println("|---|---|---|---|---|");
        stats.forEach((name, s) -> System.out.println(s.toRow(name)));
    }

    private void playRound(String name, int seatCount, Stats stats) throws Exception {
        ReservationService service = new ReservationService(strategies, name);
        Long concertId = jdbc.queryForObject(
                "INSERT INTO concert (title, starts_at) VALUES ('성능 비교', now()) RETURNING id", Long.class);
        try {
            List<Long> seatIds = jdbc.queryForList("""
                    INSERT INTO seat (concert_id, seat_number, status)
                    SELECT ?, 'B-' || n, 'AVAILABLE' FROM generate_series(1, ?) n RETURNING id
                    """, Long.class, concertId, seatCount);

            List<Callable<Boolean>> requests = new ArrayList<>();
            for (int i = 0; i < USERS; i++) {
                long seatId = seatIds.get(i % seatCount);
                long userId = i + 1;
                requests.add(() -> {
                    try {
                        service.reserve(seatId, userId);
                        return true;
                    } catch (SeatAlreadyReservedException e) {
                        return false;
                    }
                });
            }
            ConcurrentRunner.Result result = ConcurrentRunner.run(requests);

            Integer rows = jdbc.queryForObject("""
                    SELECT count(*) FROM reservation r JOIN seat s ON s.id = r.seat_id WHERE s.concert_id = ?
                    """, Integer.class, concertId);
            stats.add(result, rows - seatCount);
        } finally {
            jdbc.update("DELETE FROM reservation WHERE seat_id IN (SELECT id FROM seat WHERE concert_id = ?)", concertId);
            jdbc.update("DELETE FROM seat WHERE concert_id = ?", concertId);
            jdbc.update("DELETE FROM concert WHERE id = ?", concertId);
        }
    }

    private static class Stats {

        private final List<long[]> nanos = new ArrayList<>();
        private long elapsedNanos;
        private int duplicates;

        void add(ConcurrentRunner.Result result, int duplicates) {
            this.nanos.add(result.nanos());
            this.elapsedNanos += result.elapsedNanos();
            this.duplicates += duplicates;
        }

        String toRow(String name) {
            long[] all = nanos.stream().flatMapToLong(LongStream::of).toArray();
            double throughput = all.length / (elapsedNanos / 1_000_000_000.0);
            double average = LongStream.of(all).average().orElse(0) / 1_000_000.0;
            return "| %s | %d건 | %.0f | %.1f | %.1f |".formatted(
                    name, duplicates, throughput, average, ConcurrentRunner.percentileMillis(all, 0.95));
        }
    }
}
