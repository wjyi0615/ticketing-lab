package com.ticketinglab.notification;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;

/** 보내야 할 예매 완료 알림. 예매 확정과 같은 트랜잭션에서 저장하므로, 확정된 예매에는 반드시 있다. */
@Entity
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private UUID orderId;

    private Long userId;

    private Instant createdAt;

    private Instant claimedAt;

    private Instant sentAt;

    protected Notification() {
    }

    public Notification(UUID orderId, Long userId) {
        this.orderId = orderId;
        this.userId = userId;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public Long getUserId() {
        return userId;
    }
}
