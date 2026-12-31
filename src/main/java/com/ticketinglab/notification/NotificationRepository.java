package com.ticketinglab.notification;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    @Query("""
            select n from Notification n
            where n.sentAt is null and (n.claimedAt is null or n.claimedAt <= :before)
            order by n.id
            """)
    List<Notification> findUnsent(@Param("before") Instant before, Limit limit);

    // 여러 서버가 같은 알림을 보고 있어도 1을 받은 서버만 보낸다. 맡은 서버가 죽으면 시간이 지나 다른 서버가 맡는다.
    @Transactional
    @Modifying
    @Query("""
            update Notification n set n.claimedAt = :now
            where n.id = :id and n.sentAt is null and (n.claimedAt is null or n.claimedAt <= :before)
            """)
    int claim(@Param("id") Long id, @Param("now") Instant now, @Param("before") Instant before);

    @Transactional
    @Modifying
    @Query("update Notification n set n.sentAt = :now where n.id = :id")
    void markSent(@Param("id") Long id, @Param("now") Instant now);
}
