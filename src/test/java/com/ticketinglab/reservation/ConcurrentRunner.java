package com.ticketinglab.reservation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** 여러 요청을 한꺼번에 보내고 성공 수와 응답 시간을 잰다. */
final class ConcurrentRunner {

    /** nanos: 요청별 응답 시간, elapsedNanos: 전체가 끝날 때까지 걸린 시간 */
    record Result(int success, long[] nanos, long elapsedNanos) {
    }

    private record Response(boolean success, long nanos) {
    }

    private ConcurrentRunner() {
    }

    /** 요청마다 스레드를 하나씩 두고, 모두 준비되면 동시에 시작한다. true는 성공, false는 정상적인 실패다. */
    static Result run(List<Callable<Boolean>> requests) throws Exception {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Response>> futures = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(requests.size())) {
            for (Callable<Boolean> request : requests) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    long begin = System.nanoTime();
                    boolean success = request.call();
                    return new Response(success, System.nanoTime() - begin);
                }));
            }
            ready.await();
            long begin = System.nanoTime();
            start.countDown();

            int success = 0;
            long[] nanos = new long[requests.size()];
            for (int i = 0; i < nanos.length; i++) {
                Response response = futures.get(i).get(); // 예상 못 한 예외는 여기서 드러난다
                nanos[i] = response.nanos();
                if (response.success()) {
                    success++;
                }
            }
            return new Result(success, nanos, System.nanoTime() - begin);
        }
    }

    static double percentileMillis(long[] nanos, double percentile) {
        long[] sorted = nanos.clone();
        Arrays.sort(sorted);
        int index = (int) Math.ceil(sorted.length * percentile) - 1;
        return sorted[Math.max(index, 0)] / 1_000_000.0;
    }
}
