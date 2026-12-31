package com.ticketinglab.order;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 상태 변경은 모두 "지금 상태가 이럴 때만" 바꾸고 바뀐 행 수를 돌려준다. 1을 받은 쪽만 다음 일을 한다. */
public interface OrderRepository extends JpaRepository<TicketOrder, UUID> {

    // 결제하러 가기 전에 남기는 기록. 이미 PAYING이어도 다시 시도할 수 있다.
    @Modifying
    @Query("""
            update TicketOrder o set o.status = com.ticketinglab.order.OrderStatus.PAYING, o.payingAt = :now
            where o.id = :id and (o.status = com.ticketinglab.order.OrderStatus.PAYING
                or (o.status = com.ticketinglab.order.OrderStatus.PENDING and o.expiresAt > :now))
            """)
    int startPaying(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying
    @Query("""
            update TicketOrder o set o.status = com.ticketinglab.order.OrderStatus.CONFIRMED
            where o.id = :id and o.status in (com.ticketinglab.order.OrderStatus.PENDING, com.ticketinglab.order.OrderStatus.PAYING)
            """)
    int confirm(@Param("id") UUID id);

    // PAYING은 돈이 나갔을 수 있으므로 만료시키지 않는다.
    @Modifying
    @Query("""
            update TicketOrder o set o.status = com.ticketinglab.order.OrderStatus.EXPIRED
            where o.id = :id and o.status = com.ticketinglab.order.OrderStatus.PENDING and o.expiresAt <= :now
            """)
    int expire(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying
    @Query("""
            update TicketOrder o set o.status = com.ticketinglab.order.OrderStatus.PENDING
            where o.id = :id and o.status = com.ticketinglab.order.OrderStatus.PAYING and o.payingAt <= :before
            """)
    int stopPaying(@Param("id") UUID id, @Param("before") Instant before);

    // 만료된 주문의 결제를 다 확인했다. payingAt이 비면 다시 확인하지 않는다.
    @Modifying
    @Query("""
            update TicketOrder o set o.payingAt = null
            where o.id = :id and o.status = com.ticketinglab.order.OrderStatus.EXPIRED
            """)
    int finishExpired(@Param("id") UUID id);

    List<TicketOrder> findTop100ByStatusAndExpiresAtBefore(OrderStatus status, Instant now);

    List<TicketOrder> findTop100ByStatusAndPayingAtBefore(OrderStatus status, Instant before);
}
