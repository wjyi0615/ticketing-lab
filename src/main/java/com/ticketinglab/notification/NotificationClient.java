package com.ticketinglab.notification;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** 외부 알림 서버(여기서는 fake-notify) 호출. */
@Component
public class NotificationClient {

    private final RestClient client;

    public NotificationClient(@Value("${notification.url}") String url) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    /** 예매 완료를 알린다. 주문 번호를 멱등키로 보내므로 다시 보내도 이용자는 한 번만 받는다. */
    public void send(UUID orderId, Long userId) {
        client.post()
                .uri("/notifications?orderId={orderId}&userId={userId}", orderId, userId)
                .header("Idempotency-Key", orderId.toString())
                .retrieve().toBodilessEntity();
    }
}
