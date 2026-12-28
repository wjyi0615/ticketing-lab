package com.ticketinglab.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import com.ticketinglab.concert.Concert;
import com.ticketinglab.concert.ConcertRepository;
import com.ticketinglab.concert.Seat;
import com.ticketinglab.concert.SeatRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

// 여기에 @Transactional을 붙이면 안 된다. 다른 스레드가 커밋 전 좌석을 볼 수 없다.
@SpringBootTest
class ReservationConcurrencyTest {

    private static final int USERS = 100;

    @Autowired
    ReservationService reservationService;

    @Autowired
    ReservationRepository reservationRepository;

    @Autowired
    SeatRepository seatRepository;

    @Autowired
    ConcertRepository concertRepository;

    Concert concert;
    Seat seat;

    @BeforeEach
    void setUp() {
        concert = concertRepository.save(new Concert("동시성 테스트", Instant.now()));
        seat = seatRepository.save(new Seat(concert, "T-1"));
    }

    @AfterEach
    void tearDown() {
        reservationRepository.deleteAll(reservationRepository.findBySeatId(seat.getId()));
        seatRepository.deleteById(seat.getId());
        concertRepository.deleteById(concert.getId());
    }

    @Test
    void 같은_좌석에_100명이_동시에_요청하면_한_명만_성공한다() throws Exception {
        CountDownLatch ready = new CountDownLatch(USERS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        int success = 0;

        try (ExecutorService executor = Executors.newFixedThreadPool(USERS)) {
            for (long userId = 1; userId <= USERS; userId++) {
                long id = userId;
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(); // 100명이 모두 준비될 때까지 기다린다
                    try {
                        reservationService.reserve(seat.getId(), id);
                        return true;
                    } catch (SeatAlreadyReservedException e) {
                        return false; // 이미 팔린 좌석: 정상적인 실패
                    }
                }));
            }
            ready.await();
            start.countDown();
            for (Future<Boolean> result : results) {
                if (result.get()) { // 예상 못 한 예외는 여기서 테스트를 실패시킨다
                    success++;
                }
            }
        }

        int rows = reservationRepository.findBySeatId(seat.getId()).size();
        System.out.printf("성공 응답 %d건, DB 예매 %d건, 중복 %d건%n", success, rows, rows - 1);

        assertThat(rows).isEqualTo(1);
        assertThat(success).isEqualTo(1);
    }
}
