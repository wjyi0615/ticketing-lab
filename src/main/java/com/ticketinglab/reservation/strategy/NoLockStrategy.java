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
 * 락 없음. 읽고 나서 바꾸기 전에 다른 요청이 끼어들어 중복 예매가 생긴다.
 * 비교용으로만 남겨둔다.
 */
@Component("no-lock")
public class NoLockStrategy implements ReservationStrategy {

    private final SeatRepository seatRepository;
    private final ReservationRepository reservationRepository;

    public NoLockStrategy(SeatRepository seatRepository, ReservationRepository reservationRepository) {
        this.seatRepository = seatRepository;
        this.reservationRepository = reservationRepository;
    }

    @Override
    @Transactional
    public Reservation reserve(Long seatId, Long userId) {
        Seat seat = seatRepository.findById(seatId)
                .orElseThrow(() -> new NotFoundException("좌석을 찾을 수 없습니다: " + seatId));

        if (!seat.isAvailable()) {
            throw new SeatAlreadyReservedException(seatId);
        }

        seat.reserve();
        return reservationRepository.save(new Reservation(seatId, userId));
    }
}
