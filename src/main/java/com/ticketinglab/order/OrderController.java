package com.ticketinglab.order;

import com.ticketinglab.payment.PaymentService;
import com.ticketinglab.reservation.SeatAlreadyReservedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orders;
    private final PaymentService payments;

    public OrderController(OrderService orders, PaymentService payments) {
        this.orders = orders;
        this.payments = payments;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse hold(@Valid @RequestBody OrderRequest request) {
        try {
            return OrderResponse.of(orders.hold(request.seatId(), request.userId()));
        } catch (OptimisticLockingFailureException e) {
            throw new SeatAlreadyReservedException(request.seatId());
        }
    }

    @GetMapping("/{orderId}")
    public OrderResponse find(@PathVariable("orderId") UUID orderId) {
        return OrderResponse.of(orders.find(orderId));
    }

    @PostMapping("/{orderId}/payment")
    public OrderResponse pay(@PathVariable("orderId") UUID orderId) {
        payments.pay(orderId);
        return OrderResponse.of(orders.find(orderId));
    }

    public record OrderRequest(@NotNull Long seatId, @NotNull Long userId) {
    }

    public record OrderResponse(UUID orderId, Long seatId, int amount, OrderStatus status, Instant expiresAt) {

        static OrderResponse of(TicketOrder order) {
            return new OrderResponse(order.getId(), order.getSeatId(), order.getAmount(), order.getStatus(), order.getExpiresAt());
        }
    }
}
