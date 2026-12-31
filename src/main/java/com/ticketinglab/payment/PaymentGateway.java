package com.ticketinglab.payment;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 외부 결제 서버(여기서는 fake-pg) 호출. */
@Component
public class PaymentGateway {

    private final RestClient client;

    public PaymentGateway(@Value("${payment.gateway-url}") String url) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    /** 결제한다. idempotencyKey가 같으면 결제 서버가 한 번만 결제하고 같은 결과를 돌려준다. null이면 부를 때마다 결제된다. */
    public void charge(UUID orderId, int amount, String idempotencyKey) {
        call(() -> client.post()
                .uri("/payments?orderId={orderId}&amount={amount}", orderId, amount)
                .headers(headers -> {
                    if (idempotencyKey != null) {
                        headers.set("Idempotency-Key", idempotencyKey);
                    }
                })
                .retrieve().toBodilessEntity());
    }

    public boolean isPaid(UUID orderId) {
        return call(() -> client.get().uri("/payments/{orderId}", orderId)
                .retrieve().body(PaymentResult.class)).paid();
    }

    public void cancel(UUID orderId) {
        call(() -> client.delete().uri("/payments/{orderId}", orderId).retrieve().toBodilessEntity());
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException e) {
            throw new PaymentGatewayException(e);
        }
    }

    record PaymentResult(boolean paid) {
    }
}
