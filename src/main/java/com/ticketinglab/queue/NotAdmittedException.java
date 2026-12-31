package com.ticketinglab.queue;

public class NotAdmittedException extends RuntimeException {

    public NotAdmittedException() {
        super("대기열을 통과한 뒤에 이용할 수 있습니다");
    }
}
