package com.ticketinglab.order;

/** PENDING(좌석을 잡음) → PAYING(결제 시도 중) → CONFIRMED(예매 확정), 시간 안에 결제하지 않으면 EXPIRED */
public enum OrderStatus {
    PENDING, PAYING, CONFIRMED, EXPIRED
}
