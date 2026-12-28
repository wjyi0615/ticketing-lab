package com.ticketinglab.reservation.strategy;

import com.ticketinglab.common.NotFoundException;
import com.ticketinglab.concert.Seat;
import com.ticketinglab.concert.SeatRepository;
import com.ticketinglab.reservation.Reservation;
import com.ticketinglab.reservation.ReservationRepository;
import com.ticketinglab.reservation.SeatAlreadyReservedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 비관적 락. 읽을 때 좌석을 잠가서 다음 요청은 앞 요청이 끝날 때까지 기다린다.
 * 잠금은 트랜잭션이 끝날 때 풀린다.
 */
@Component("pessimistic")
public class PessimisticLockStrategy implements ReservationStrategy {

    private final SeatRepository seatRepository;
    private final ReservationRepository reservationRepository;

    public PessimisticLockStrategy(SeatRepository seatRepository, ReservationRepository reservationRepository) {
        this.seatRepository = seatRepository;
        this.reservationRepository = reservationRepository;
    }

    @Override
    @Transactional
    public Reservation reserve(Long seatId, Long userId) {
        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .orElseThrow(() -> new NotFoundException("좌석을 찾을 수 없습니다: " + seatId));

        if (!seat.isAvailable()) {
            throw new SeatAlreadyReservedException(seatId);
        }

        seat.reserve();
        return reservationRepository.save(new Reservation(seatId, userId));
    }
}
