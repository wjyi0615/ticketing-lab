package com.ticketinglab.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ticketinglab.notification.NotificationClient;
import com.ticketinglab.notification.NotificationJob;
import com.ticketinglab.payment.OrderNotPayableException;
import com.ticketinglab.payment.PaymentGateway;
import com.ticketinglab.payment.PaymentGatewayException;
import com.ticketinglab.payment.PaymentRecoveryJob;
import com.ticketinglab.payment.PaymentService;
import com.ticketinglab.reservation.SeatAlreadyReservedException;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;

/** 결제 서버는 가짜 객체로 대신한다. 실제로 서버를 죽이는 실험은 load/pay.sh에 있다. */
@SpringBootTest(properties = "payment.recover-after-seconds=0")
class PaymentTest {

    @Autowired
    OrderService orders;

    @Autowired
    PaymentService payments;

    @Autowired
    PaymentRecoveryJob recovery;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    NotificationJob notificationJob;

    @MockitoBean
    PaymentGateway gateway;

    @MockitoBean
    NotificationClient notificationClient;

    Long concertId;
    Long seatId;

    @BeforeEach
    void 좌석_만들기() {
        concertId = jdbc.queryForObject(
                "INSERT INTO concert (title, starts_at) VALUES ('결제 테스트', now()) RETURNING id", Long.class);
        seatId = jdbc.queryForObject(
                "INSERT INTO seat (concert_id, seat_number, status) VALUES (?, 'P-1', 'AVAILABLE') RETURNING id", Long.class, concertId);
    }

    @AfterEach
    void 지우기() {
        jdbc.update("DELETE FROM notification WHERE order_id IN (SELECT id FROM orders WHERE seat_id = ?)", seatId);
        jdbc.update("DELETE FROM reservation WHERE seat_id = ?", seatId);
        jdbc.update("DELETE FROM orders WHERE seat_id = ?", seatId);
        jdbc.update("DELETE FROM seat WHERE id = ?", seatId);
        jdbc.update("DELETE FROM concert WHERE id = ?", concertId);
    }

    @Test
    void 잡은_좌석은_다른_사람이_잡을_수_없다() {
        orders.hold(seatId, 1L);

        assertThatThrownBy(() -> orders.hold(seatId, 2L)).isInstanceOf(SeatAlreadyReservedException.class);
    }

    @Test
    void 동시에_열_번_결제해도_멱등키는_같고_예매는_한_번이다() throws Exception {
        TicketOrder order = orders.hold(seatId, 1L);

        List<Future<?>> requests = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                requests.add(executor.submit(() -> payments.pay(order.getId())));
            }
        }
        for (Future<?> request : requests) {
            request.get(); // 열 번 모두 정상 응답이어야 한다
        }

        assertThat(reservations()).isEqualTo(1);
        verify(gateway, never()).charge(any(), anyInt(), eq(null));
    }

    @Test
    void 결제_직후_멈춘_주문은_복구_작업이_확정한다() {
        TicketOrder order = orders.hold(seatId, 1L);
        when(gateway.isPaid(order.getId())).thenReturn(true);
        orders.startPaying(order.getId()); // 여기서 서버가 죽었다고 본다

        recovery.run();

        assertThat(orders.find(order.getId()).getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(reservations()).isEqualTo(1);
    }

    @Test
    void 시간이_지나면_좌석이_풀리고_결제할_수_없다() {
        TicketOrder order = orders.hold(seatId, 1L);
        expireNow(order);

        orders.expire(order);

        assertThatThrownBy(() -> payments.pay(order.getId())).isInstanceOf(OrderNotPayableException.class);
        verify(gateway, never()).charge(any(), anyInt(), any());
        orders.hold(seatId, 2L); // 다른 사람이 잡을 수 있다
    }

    @Test
    void 결제하는_사이_만료되면_결제를_취소한다() {
        TicketOrder order = orders.hold(seatId, 1L);
        doAnswer(call -> jdbc.update("UPDATE orders SET status = 'EXPIRED' WHERE id = ?", order.getId()))
                .when(gateway).charge(any(), anyInt(), any());

        assertThatThrownBy(() -> payments.pay(order.getId())).isInstanceOf(OrderNotPayableException.class);

        verify(gateway).cancel(order.getId());
        assertThat(reservations()).isZero();
    }

    @Test
    void 취소하기_전에_서버가_죽으면_복구_작업이_취소한다() {
        TicketOrder order = expiredWithMoneyTaken();

        recovery.run();

        verify(gateway, atLeastOnce()).cancel(order.getId());
        assertThat(needsRefundCheck(order)).isFalse();
    }

    @Test
    void 취소가_실패하면_다음에_다시_취소한다() {
        doThrow(new PaymentGatewayException(null)).doNothing().when(gateway).cancel(any());
        TicketOrder order = expiredWithMoneyTaken();

        recovery.run();
        recovery.run();

        verify(gateway, atLeast(2)).cancel(order.getId());
        assertThat(needsRefundCheck(order)).isFalse();
    }

    // 돈은 나갔는데 주문이 만료됐고, 취소하기 전에 서버가 죽었다고 본다.
    private TicketOrder expiredWithMoneyTaken() {
        TicketOrder order = orders.hold(seatId, 1L);
        when(gateway.isPaid(order.getId())).thenReturn(true);
        jdbc.update("UPDATE orders SET status = 'EXPIRED', paying_at = now() - interval '1 minute' WHERE id = ?", order.getId());
        return order;
    }

    private boolean needsRefundCheck(TicketOrder order) {
        return jdbc.queryForObject("SELECT paying_at IS NOT NULL FROM orders WHERE id = ?", Boolean.class, order.getId());
    }

    @Test
    void 확정하고_응답하기_전에_죽어도_알림은_간다() {
        TicketOrder order = orders.hold(seatId, 1L);
        orders.startPaying(order.getId());
        orders.confirm(order); // 여기서 서버가 죽었다고 본다. 이미 확정돼 복구 작업은 이 주문을 보지 않는다

        recovery.run();
        notificationJob.run();

        verify(gateway, never()).isPaid(order.getId());
        verify(notificationClient, timeout(3000)).send(order.getId(), 1L);
    }

    @Test
    void 여러_번_확정하고_여러_번_보내도_알림은_한_번이다() throws Exception {
        TicketOrder order = orders.hold(seatId, 1L);
        try (ExecutorService executor = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                executor.submit(() -> orders.confirm(order));
            }
        }

        try (ExecutorService executor = Executors.newFixedThreadPool(10)) {
            for (int i = 0; i < 10; i++) {
                executor.submit(notificationJob::run);
            }
        }

        verify(notificationClient, timeout(3000).times(1)).send(order.getId(), 1L);
        assertThat(unsent(order)).isZero();
    }

    @Test
    void 알림_서버가_응답하지_않으면_나중에_다시_보낸다() {
        TicketOrder order = orders.hold(seatId, 1L);
        doThrow(new ResourceAccessException("응답 없음")).doNothing().when(notificationClient).send(order.getId(), 1L);
        orders.confirm(order);

        notificationJob.run();
        verify(notificationClient, timeout(3000).times(1)).send(order.getId(), 1L);
        assertThat(unsent(order)).isEqualTo(1);

        jdbc.update("UPDATE notification SET claimed_at = now() - interval '1 minute' WHERE order_id = ?", order.getId());
        notificationJob.run();
        verify(notificationClient, timeout(3000).times(2)).send(order.getId(), 1L);
    }

    private int unsent(TicketOrder order) {
        return jdbc.queryForObject("SELECT count(*) FROM notification WHERE order_id = ? AND sent_at IS NULL", Integer.class, order.getId());
    }

    private void expireNow(TicketOrder order) {
        jdbc.update("UPDATE orders SET expires_at = now() - interval '1 second' WHERE id = ?", order.getId());
    }

    private int reservations() {
        return jdbc.queryForObject("SELECT count(*) FROM reservation WHERE seat_id = ?", Integer.class, seatId);
    }
}
