package com.ticketinglab.payment;

import java.util.UUID;

public class OrderNotPayableException extends RuntimeException {

    public OrderNotPayableException(UUID orderId) {
        super("결제 시간이 지난 주문입니다: " + orderId);
    }
}
