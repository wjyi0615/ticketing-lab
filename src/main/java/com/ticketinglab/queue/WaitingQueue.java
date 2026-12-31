package com.ticketinglab.queue;

import com.ticketinglab.common.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Redis 대기열. 동시에 입장할 수 있는 사람 수(정원)를 정해두고 온 순서대로 들여보낸다.
 * 따로 입장시키는 작업은 없다. 대기자가 순번을 확인하러 왔을 때 빈자리가 있으면 그 자리에서 입장한다.
 */
@Component
@ConditionalOnProperty("queue.enabled")
public class WaitingQueue {

    private static final List<String> KEYS = List.of("queue:waiting", "queue:active", "queue:seen", "queue:seq");
    private static final DefaultRedisScript<Long> ENTER = script("enter");
    private static final DefaultRedisScript<Long> CHECK = script("check");
    private static final DefaultRedisScript<Long> IS_ACTIVE = script("is_active");
    private static final DefaultRedisScript<Long> LEAVE = script("leave");

    private final StringRedisTemplate redis;
    private final String maxActive;
    private final String activeSeconds;
    private final String waitingSeconds;

    public WaitingQueue(StringRedisTemplate redis,
                        @Value("${queue.max-active}") int maxActive,
                        @Value("${queue.active-seconds}") int activeSeconds,
                        @Value("${queue.waiting-seconds}") int waitingSeconds) {
        this.redis = redis;
        this.maxActive = String.valueOf(maxActive);
        this.activeSeconds = String.valueOf(activeSeconds);
        this.waitingSeconds = String.valueOf(waitingSeconds);
    }

    /** 줄을 서고 번호표를 받는다. */
    public String enter() {
        String token = UUID.randomUUID().toString();
        redis.execute(ENTER, KEYS, token);
        return token;
    }

    /** 0이면 입장, 1 이상이면 순번이다. 확인하는 순간 빈자리가 있으면 입장한다. */
    public long check(String token) {
        long position = redis.execute(CHECK, KEYS, token, maxActive, activeSeconds, waitingSeconds);
        if (position < 0) {
            throw new NotFoundException("없거나 만료된 번호표입니다");
        }
        return position;
    }

    public boolean isActive(String token) {
        return redis.execute(IS_ACTIVE, KEYS, token) == 1;
    }

    public void leave(String token) {
        redis.execute(LEAVE, KEYS, token);
    }

    private static DefaultRedisScript<Long> script(String name) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("queue/" + name + ".lua"));
        script.setResultType(Long.class);
        return script;
    }
}
