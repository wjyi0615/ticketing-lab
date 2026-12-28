package com.ticketinglab.reservation.strategy;

import com.ticketinglab.common.NotFoundException;
import com.ticketinglab.concert.SeatRepository;
import com.ticketinglab.reservation.Reservation;
import com.ticketinglab.reservation.ReservationRepository;
import com.ticketinglab.reservation.SeatAlreadyReservedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 조건부 UPDATE. "비어 있을 때만 예매로 바꾼다"를 SQL 한 번으로 처리한다.
 * 바뀐 행이 1개면 성공, 0개면 이미 팔린 좌석이다.
 */
@Component("conditional-update")
public class ConditionalUpdateStrategy implements ReservationStrategy {

    private final SeatRepository seatRepository;
    private final ReservationRepository reservationRepository;

    public ConditionalUpdateStrategy(SeatRepository seatRepository, ReservationRepository reservationRepository) {
        this.seatRepository = seatRepository;
        this.reservationRepository = reservationRepository;
    }

    @Override
    @Transactional
    public Reservation reserve(Long seatId, Long userId) {
        int updated = seatRepository.reserveIfAvailable(seatId);

        if (updated == 0) {
            if (!seatRepository.existsById(seatId)) {
                throw new NotFoundException("좌석을 찾을 수 없습니다: " + seatId);
            }
            throw new SeatAlreadyReservedException(seatId);
        }

        return reservationRepository.save(new Reservation(seatId, userId));
    }
}
