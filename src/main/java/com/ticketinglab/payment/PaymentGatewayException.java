package com.ticketinglab.payment;

/** 결제 서버에서 답을 받지 못했다. 결제가 됐는지 안 됐는지는 알 수 없다. */
public class PaymentGatewayException extends RuntimeException {

    public PaymentGatewayException(Throwable cause) {
        super("결제 결과를 확인하지 못했습니다", cause);
    }
}
