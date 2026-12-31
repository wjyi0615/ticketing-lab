package com.ticketinglab.notification;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/**
 * 저장해 둔 알림을 보낸다.
 * 보낸 뒤 기록하기 전에 서버가 죽으면 한 번 더 보낸다. 빠뜨리는 것보다 낫고, 중복은 알림 서버가 멱등키로 거른다.
 */
@Component
@ConditionalOnProperty(name = "notification.enabled", havingValue = "true")
public class NotificationJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationJob.class);

    // 알림 서버를 기다리는 시간(최대 3초)보다 길어야 보내는 중인 알림을 다른 서버가 가져가지 않는다.
    private static final Duration RETRY_AFTER = Duration.ofSeconds(10);

    private final NotificationRepository notifications;
    private final NotificationClient client;

    public NotificationJob(NotificationRepository notifications, NotificationClient client) {
        this.notifications = notifications;
        this.client = client;
    }

    @Scheduled(fixedDelay = 1000)
    public void run() {
        for (Notification notification : notifications.findUnsent(Instant.now().minus(RETRY_AFTER), Limit.of(100))) {
            Instant now = Instant.now();
            if (notifications.claim(notification.getId(), now, now.minus(RETRY_AFTER)) == 0) {
                continue;
            }
            try {
                client.send(notification.getOrderId(), notification.getUserId());
                notifications.markSent(notification.getId(), Instant.now());
            } catch (RestClientException e) {
                log.warn("알림 전송 실패, 다음에 다시 시도: {}", notification.getOrderId());
            }
        }
    }
}
