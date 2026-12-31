package com.ticketinglab.payment;

import java.util.UUID;

public interface PaymentFlow {

    /** 정상적으로 끝나면 주문이 확정된 상태다. */
    void pay(UUID orderId);
}
