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
     * 실험 1: 락이 없는 예매. 여러 명이 동시에 요청하면 같은 좌석이 여러 번 팔린다.
     *
     * 1번과 3번 사이에 다른 요청이 끼어들 수 있다는 게 문제다.
     * &#64;Transactional만으로는 막지 못한다.
     */
    @Transactional
    public Reservation reserve(Long seatId, Long userId) {
        // 1. 좌석을 읽고
        Seat seat = seatRepository.findById(seatId)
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
