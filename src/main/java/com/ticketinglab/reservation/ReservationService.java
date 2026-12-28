package com.ticketinglab.reservation;

import com.ticketinglab.common.NotFoundException;
import com.ticketinglab.concert.Seat;
import com.ticketinglab.concert.SeatRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {

    private final SeatRepository seatRepository;
    private final ReservationRepository reservationRepository;

    public ReservationService(SeatRepository seatRepository, ReservationRepository reservationRepository) {
        this.seatRepository = seatRepository;
        this.reservationRepository = reservationRepository;
    }

    /**
     * 실험 2-1: 비관적 락. 좌석을 읽을 때 잠가서, 다음 요청은 앞 요청이 끝날 때까지 기다린다.
     *
     * 잠금은 트랜잭션이 끝날 때 풀리므로 &#64;Transactional이 꼭 필요하다.
     */
    @Transactional
    public Reservation reserve(Long seatId, Long userId) {
        // 1. 좌석을 잠그면서 읽고
        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .orElseThrow(() -> new NotFoundException("좌석을 찾을 수 없습니다: " + seatId));

        // 2. 비어 있는지 확인하고
        if (!seat.isAvailable()) {
            throw new SeatAlreadyReservedException(seatId);
        }

        // 3. 예매로 바꾼다 (seat의 UPDATE는 커밋할 때 나간다: 변경 감지)
        seat.reserve();
        return reservationRepository.save(new Reservation(seatId, userId));
    }
}
