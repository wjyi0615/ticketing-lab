package com.ticketinglab.order;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** 좌석을 잡고 결제를 기다리는 주문. 상태는 OrderRepository의 조건부 UPDATE로만 바꾼다. */
@Entity
@Table(name = "orders")
public class TicketOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private Long seatId;

    private Long userId;

    private int amount;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private Instant expiresAt;

    private Instant payingAt;

    protected TicketOrder() {
    }

    public TicketOrder(Long seatId, Long userId, int amount, Instant expiresAt) {
        this.seatId = seatId;
        this.userId = userId;
        this.amount = amount;
        this.status = OrderStatus.PENDING;
        this.expiresAt = expiresAt;
    }

    public UUID getId() {
        return id;
    }

    public Long getSeatId() {
        return seatId;
    }

    public Long getUserId() {
        return userId;
    }

    public int getAmount() {
        return amount;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
