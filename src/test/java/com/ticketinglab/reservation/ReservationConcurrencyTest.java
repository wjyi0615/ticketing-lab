package com.ticketinglab.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import com.ticketinglab.concert.Concert;
import com.ticketinglab.concert.ConcertRepository;
import com.ticketinglab.concert.Seat;
import com.ticketinglab.concert.SeatRepository;
import com.ticketinglab.reservation.strategy.ReservationStrategy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

// 여기에 @Transactional을 붙이면 안 된다. 다른 스레드가 커밋 전 좌석을 볼 수 없다.
@SpringBootTest
class ReservationConcurrencyTest {

    private static final int USERS = 100;

    @Autowired
    Map<String, ReservationStrategy> strategies;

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

    @ParameterizedTest
    @ValueSource(strings = {"pessimistic", "optimistic", "conditional-update"})
    void 같은_좌석에_100명이_동시에_요청하면_한_명만_성공한다(String strategy) throws Exception {
        ReservationService service = new ReservationService(strategies, strategy);
        List<Callable<Boolean>> requests = new ArrayList<>();
        for (long userId = 1; userId <= USERS; userId++) {
            long id = userId;
            requests.add(() -> {
                try {
                    service.reserve(seat.getId(), id);
                    return true;
                } catch (SeatAlreadyReservedException e) {
                    return false;
                }
            });
        }

        int success = ConcurrentRunner.run(requests).success();

        int rows = reservationRepository.findBySeatId(seat.getId()).size();
        System.out.printf("[%s] 성공 응답 %d건, DB 예매 %d건, 중복 %d건%n", strategy, success, rows, rows - 1);
        assertThat(rows).isEqualTo(1);
        assertThat(success).isEqualTo(1);
    }
}
