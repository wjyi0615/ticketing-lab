package com.ticketinglab.payment;

import com.ticketinglab.order.OrderService;
import com.ticketinglab.order.OrderStatus;
import com.ticketinglab.order.TicketOrder;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 결제하고 확정한다. 평소에는 잘 되지만 문제가 두 가지 있다.
 * - 결제와 확정 사이에 서버가 죽으면 돈만 나가고, 그 사실이 우리 DB 어디에도 남지 않는다.
 * - 이용자가 다시 누르면 또 결제된다.
 */
@Component("naive")
public class NaivePaymentFlow implements PaymentFlow {

    private final OrderService orders;
    private final PaymentGateway gateway;

    public NaivePaymentFlow(OrderService orders, PaymentGateway gateway) {
        this.orders = orders;
        this.gateway = gateway;
    }

    @Override
    public void pay(UUID orderId) {
        TicketOrder order = orders.find(orderId);
        if (order.getStatus() == OrderStatus.CONFIRMED) {
            return;
        }
        if (order.getStatus() == OrderStatus.EXPIRED) {
            throw new OrderNotPayableException(orderId);
        }

        gateway.charge(orderId, order.getAmount(), null);

        if (!orders.confirm(order) && orders.find(orderId).getStatus() != OrderStatus.CONFIRMED) {
            throw new OrderNotPayableException(orderId);
        }
    }
}
