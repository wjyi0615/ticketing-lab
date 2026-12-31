package com.ticketinglab.payment;

import com.ticketinglab.order.OrderService;
import com.ticketinglab.order.OrderStatus;
import com.ticketinglab.order.TicketOrder;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 1. 결제하러 간다고 DB에 먼저 남긴다. 서버가 죽어도 PaymentRecoveryJob이 이 기록을 보고 마무리한다.
 * 2. 주문 번호를 멱등키로 보낸다. 몇 번을 다시 보내도 결제 서버가 한 번만 결제한다.
 * 3. 확정은 처음 한 번만 된다. 그사이 주문이 만료됐다면 결제를 취소한다.
 */
@Component("safe")
public class SafePaymentFlow implements PaymentFlow {

    private final OrderService orders;
    private final PaymentGateway gateway;

    public SafePaymentFlow(OrderService orders, PaymentGateway gateway) {
        this.orders = orders;
        this.gateway = gateway;
    }

    @Override
    public void pay(UUID orderId) {
        TicketOrder order = orders.find(orderId);
        if (!orders.startPaying(orderId)) {
            requireConfirmed(orderId);
            return;
        }

        gateway.charge(orderId, order.getAmount(), orderId.toString());

        if (!orders.confirm(order) && orders.find(orderId).getStatus() != OrderStatus.CONFIRMED) {
            gateway.cancel(orderId);
            throw new OrderNotPayableException(orderId);
        }
    }

    private void requireConfirmed(UUID orderId) {
        if (orders.find(orderId).getStatus() != OrderStatus.CONFIRMED) {
            throw new OrderNotPayableException(orderId);
        }
    }
}
