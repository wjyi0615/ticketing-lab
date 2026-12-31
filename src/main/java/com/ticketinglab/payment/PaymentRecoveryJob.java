package com.ticketinglab.payment;

import com.ticketinglab.order.OrderService;
import com.ticketinglab.order.TicketOrder;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 결제하다 멈춘 주문을 결제 서버에 물어보고 마무리한다.
 * 결제됐으면 확정하고, 안 됐으면 다시 결제할 수 있게 되돌린다(시간이 지났으면 곧 만료된다).
 * 이미 만료된 주문에 돈이 나갔으면 결제를 취소한다.
 */
@Component
@ConditionalOnProperty(name = "payment.flow", havingValue = "safe")
public class PaymentRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentRecoveryJob.class);

    private final OrderService orders;
    private final PaymentGateway gateway;
    private final Duration recoverAfter;

    // recoverAfter는 결제 서버 응답을 기다리는 시간(3초)보다 길어야 진행 중인 결제를 건드리지 않는다.
    public PaymentRecoveryJob(OrderService orders, PaymentGateway gateway,
                              @Value("${payment.recover-after-seconds}") int recoverAfterSeconds) {
        this.orders = orders;
        this.gateway = gateway;
        this.recoverAfter = Duration.ofSeconds(recoverAfterSeconds);
    }

    @Scheduled(fixedDelay = 2000)
    public void run() {
        Instant before = Instant.now().minus(recoverAfter);
        orders.findStuckPaying(before).forEach(order -> tryRecover(order, () -> finishPaying(order, before)));
        orders.findExpiredAfterPaying(before).forEach(order -> tryRecover(order, () -> refundExpired(order)));
    }

    private void finishPaying(TicketOrder order, Instant before) {
        if (gateway.isPaid(order.getId())) {
            orders.confirm(order);
        } else {
            orders.stopPaying(order, before);
        }
    }

    // 취소까지 끝나야 확인을 마친 것으로 남긴다. 그 전에 실패하거나 서버가 죽으면 다음 번에 다시 한다.
    private void refundExpired(TicketOrder order) {
        if (gateway.isPaid(order.getId())) {
            gateway.cancel(order.getId());
        }
        orders.finishExpired(order);
    }

    private void tryRecover(TicketOrder order, Runnable recovery) {
        try {
            recovery.run();
        } catch (PaymentGatewayException e) {
            log.warn("결제 서버에 연결하지 못해 다음에 다시 시도: {}", order.getId());
        }
    }
}
