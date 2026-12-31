package com.ticketinglab.queue;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/queue/tokens")
@ConditionalOnProperty("queue.enabled")
public class QueueController {

    private final WaitingQueue queue;

    public QueueController(WaitingQueue queue) {
        this.queue = queue;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QueueResponse enter() {
        String token = queue.enter();
        return QueueResponse.of(token, queue.check(token));
    }

    @GetMapping("/{token}")
    public QueueResponse check(@PathVariable("token") String token) {
        return QueueResponse.of(token, queue.check(token));
    }

    @DeleteMapping("/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable("token") String token) {
        queue.leave(token);
    }

    /** position이 0이면 입장. 대기 중이면 retryAfterMs 뒤에 다시 확인하면 된다. */
    public record QueueResponse(String token, boolean admitted, long position, long retryAfterMs) {

        // 뒤에 있는 사람일수록 드물게 확인하게 해서 확인 요청 자체가 부하가 되지 않게 한다.
        static QueueResponse of(String token, long position) {
            long retryAfterMs = position == 0 ? 0 : Math.min(500 + position * 2, 5000);
            return new QueueResponse(token, position == 0, position, retryAfterMs);
        }
    }
}
