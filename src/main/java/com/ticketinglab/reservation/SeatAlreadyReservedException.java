package com.ticketinglab.reservation;

public class SeatAlreadyReservedException extends RuntimeException {

    public SeatAlreadyReservedException(Long seatId) {
        super("이미 예매된 좌석입니다: " + seatId);
    }
}
