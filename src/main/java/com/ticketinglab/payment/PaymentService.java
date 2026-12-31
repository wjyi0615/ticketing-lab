package com.ticketinglab.payment;

import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 설정(payment.flow)에서 고른 방식으로 결제한다. */
@Service
public class PaymentService {

    private final PaymentFlow flow;

    public PaymentService(Map<String, PaymentFlow> flows, @Value("${payment.flow}") String name) {
        this.flow = flows.get(name);
        if (this.flow == null) {
            throw new IllegalArgumentException("알 수 없는 결제 방식: " + name + ", 가능한 값: " + flows.keySet());
        }
    }

    public void pay(UUID orderId) {
        flow.pay(orderId);
    }
}
