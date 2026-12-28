package com.ticketinglab.reservation.strategy;

import com.ticketinglab.common.NotFoundException;
import com.ticketinglab.concert.VersionedSeat;
import com.ticketinglab.concert.VersionedSeatRepository;
import com.ticketinglab.reservation.Reservation;
import com.ticketinglab.reservation.ReservationRepository;
import com.ticketinglab.reservation.SeatAlreadyReservedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 낙관적 락. 잠그지 않고 진행한 뒤, 저장할 때 버전이 그대로인지 검증한다.
 * 그사이 다른 요청이 먼저 바꿨다면 커밋할 때 OptimisticLockingFailureException이 난다.
 * 예외는 이 메서드가 끝난 뒤(커밋 시점)에 나므로 ReservationService에서 처리한다.
 */
@Component("optimistic")
public class OptimisticLockStrategy implements ReservationStrategy {

    private final VersionedSeatRepository versionedSeatRepository;
    private final ReservationRepository reservationRepository;

    public OptimisticLockStrategy(VersionedSeatRepository versionedSeatRepository, ReservationRepository reservationRepository) {
        this.versionedSeatRepository = versionedSeatRepository;
        this.reservationRepository = reservationRepository;
    }

    @Override
    @Transactional
    public Reservation reserve(Long seatId, Long userId) {
        VersionedSeat seat = versionedSeatRepository.findById(seatId)
                .orElseThrow(() -> new NotFoundException("좌석을 찾을 수 없습니다: " + seatId));

        if (!seat.isAvailable()) {
            throw new SeatAlreadyReservedException(seatId);
        }

        seat.reserve();
        return reservationRepository.save(new Reservation(seatId, userId));
    }
}
