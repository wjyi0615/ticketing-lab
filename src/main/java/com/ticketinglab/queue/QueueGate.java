package com.ticketinglab.queue;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 대기열을 켜면 입장한 사람만 좌석 조회와 예매를 할 수 있다. 예매에 성공하면 자리를 비워 다음 사람을 들인다. */
@Configuration
@ConditionalOnProperty("queue.enabled")
public class QueueGate implements WebMvcConfigurer, HandlerInterceptor {

    static final String TOKEN_HEADER = "X-Queue-Token";

    private final WaitingQueue queue;

    public QueueGate(WaitingQueue queue) {
        this.queue = queue;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/concerts/*/seats", "/reservations");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String token = request.getHeader(TOKEN_HEADER);
        if (token == null || !queue.isActive(token)) {
            throw new NotAdmittedException();
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception e) {
        if (response.getStatus() == HttpStatus.CREATED.value()) {
            queue.leave(request.getHeader(TOKEN_HEADER));
        }
    }
}
