package com.ticketinglab.order;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 결제하지 않은 좌석을 푼다. 여러 서버가 동시에 돌려도 상태를 바꾼 한 서버만 좌석을 푼다. */
@Component
public class OrderExpirationJob {

    private final OrderService orders;

    public OrderExpirationJob(OrderService orders) {
        this.orders = orders;
    }

    @Scheduled(fixedDelay = 1000)
    public void run() {
        orders.findExpired().forEach(orders::expire);
    }
}
