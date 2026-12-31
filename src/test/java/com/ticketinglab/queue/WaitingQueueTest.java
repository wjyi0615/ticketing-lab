package com.ticketinglab.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ticketinglab.common.NotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 실제 Redis가 필요하다: docker compose up -d --wait */
@SpringBootTest(properties = {"queue.enabled=true", "queue.max-active=5", "queue.waiting-seconds=2"})
class WaitingQueueTest {

    @Autowired
    WaitingQueue queue;

    @Autowired
    StringRedisTemplate redis;

    @BeforeEach
    @AfterEach
    void 대기열_비우기() {
        redis.delete(List.of("queue:waiting", "queue:active", "queue:seen", "queue:seq"));
    }

    @Test
    void 백명이_동시에_확인해도_정원만큼만_입장한다() throws Exception {
        List<Future<Long>> positions = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(100)) {
            for (int i = 0; i < 100; i++) {
                positions.add(executor.submit(() -> queue.check(queue.enter())));
            }
        }

        int admitted = 0;
        for (Future<Long> position : positions) {
            if (position.get() == 0) {
                admitted++;
            }
        }
        // 확인한 순간 앞에 사람이 있었다면 아직 대기 중일 수 있으므로 5명 이하다.
        assertThat(admitted).isBetween(1, 5);
    }

    @Test
    void 온_순서대로_들어가고_자리가_나면_다음_사람이_들어간다() {
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            tokens.add(queue.enter());
        }

        assertThat(queue.check(tokens.get(6))).isEqualTo(7);
        for (int i = 0; i < 5; i++) {
            assertThat(queue.check(tokens.get(i))).isZero();
        }
        assertThat(queue.check(tokens.get(5))).isEqualTo(1);

        queue.leave(tokens.get(0));

        assertThat(queue.check(tokens.get(6))).isEqualTo(2);
        assertThat(queue.check(tokens.get(5))).isZero();
        assertThat(queue.isActive(tokens.get(5))).isTrue();
        assertThat(queue.isActive(tokens.get(6))).isFalse();
    }

    @Test
    void 확인하러_오지_않는_대기자는_빠진다() throws Exception {
        for (int i = 0; i < 5; i++) {
            queue.check(queue.enter());
        }
        String gone = queue.enter();
        assertThat(queue.check(gone)).isEqualTo(1);
        Thread.sleep(3100); // waiting-seconds보다 오래

        String next = queue.enter();

        assertThat(queue.check(next)).isEqualTo(1);
        assertThatThrownBy(() -> queue.check(gone)).isInstanceOf(NotFoundException.class);
    }
}
