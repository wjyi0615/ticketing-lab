package com.ticketinglab.reservation;

import com.ticketinglab.reservation.strategy.ReservationStrategy;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * 설정(reservation.strategy)에서 고른 방식으로 예매한다.
 * 트랜잭션은 각 방식의 reserve 메서드에서 시작하고 끝난다.
 */
@Service
public class ReservationService {

    private final ReservationStrategy strategy;

    // strategies에는 @Component 이름을 키로 모든 방식이 들어온다.
    public ReservationService(Map<String, ReservationStrategy> strategies,
                              @Value("${reservation.strategy}") String name) {
        this.strategy = strategies.get(name);
        if (this.strategy == null) {
            throw new IllegalArgumentException("알 수 없는 예매 방식: " + name + ", 가능한 값: " + strategies.keySet());
        }
    }

    public Reservation reserve(Long seatId, Long userId) {
        try {
            return strategy.reserve(seatId, userId);
        } catch (OptimisticLockingFailureException e) {
            // 먼저 저장한 요청이 좌석을 가져갔다. 좌석은 하나뿐이라 재시도하지 않는다.
            throw new SeatAlreadyReservedException(seatId);
        }
    }
}
