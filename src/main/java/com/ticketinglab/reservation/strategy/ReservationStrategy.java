package com.ticketinglab.reservation.strategy;

import com.ticketinglab.reservation.Reservation;

/** 중복 예매를 막는 방식. 구현체마다 막는 방법만 다르다. */
public interface ReservationStrategy {

    Reservation reserve(Long seatId, Long userId);
}
