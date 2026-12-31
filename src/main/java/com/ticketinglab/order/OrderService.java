package com.ticketinglab.order;

import com.ticketinglab.common.NotFoundException;
import com.ticketinglab.concert.VersionedSeat;
import com.ticketinglab.concert.VersionedSeatRepository;
import com.ticketinglab.notification.Notification;
import com.ticketinglab.notification.NotificationRepository;
import com.ticketinglab.reservation.Reservation;
import com.ticketinglab.reservation.ReservationRepository;
import com.ticketinglab.reservation.SeatAlreadyReservedException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 주문과 좌석의 상태를 함께 바꾼다. 결제 서버는 여기서 부르지 않는다(응답을 기다리는 동안 DB 커넥션을 붙잡게 된다). */
@Service
public class OrderService {

    private static final int PRICE = 50_000;

    private final OrderRepository orders;
    private final VersionedSeatRepository seats;
    private final ReservationRepository reservations;
    private final NotificationRepository notifications;
    private final Duration holdTime;

    public OrderService(OrderRepository orders, VersionedSeatRepository seats, ReservationRepository reservations,
                        NotificationRepository notifications, @Value("${order.hold-seconds}") int holdSeconds) {
        this.orders = orders;
        this.seats = seats;
        this.reservations = reservations;
        this.notifications = notifications;
        this.holdTime = Duration.ofSeconds(holdSeconds);
    }

    /** 좌석을 잡는다. 동시에 잡으면 낙관적 락으로 한 명만 성공하고, 나머지는 커밋할 때 OptimisticLockingFailureException이 난다. */
    @Transactional
    public TicketOrder hold(Long seatId, Long userId) {
        VersionedSeat seat = findSeat(seatId);
        if (!seat.isAvailable()) {
            throw new SeatAlreadyReservedException(seatId);
        }
        seat.hold();
        return orders.save(new TicketOrder(seatId, userId, PRICE, Instant.now().plus(holdTime)));
    }

    @Transactional(readOnly = true)
    public TicketOrder find(UUID orderId) {
        return orders.findById(orderId)
                .orElseThrow(() -> new NotFoundException("주문을 찾을 수 없습니다: " + orderId));
    }

    @Transactional
    public boolean startPaying(UUID orderId) {
        return orders.startPaying(orderId, Instant.now()) == 1;
    }

    /** 예매를 확정한다. 여러 번 불러도 처음 한 번만 true이고 예매와 알림도 한 번만 생긴다. */
    @Transactional
    public boolean confirm(TicketOrder order) {
        if (orders.confirm(order.getId()) == 0) {
            return false;
        }
        findSeat(order.getSeatId()).reserve();
        reservations.save(new Reservation(order.getSeatId(), order.getUserId()));
        notifications.save(new Notification(order.getId(), order.getUserId())); // 함께 커밋되므로 확정됐는데 알림이 없는 경우는 없다
        return true;
    }

    /** 시간 안에 결제하지 않은 주문을 만료시키고 좌석을 푼다. */
    @Transactional
    public void expire(TicketOrder order) {
        if (orders.expire(order.getId(), Instant.now()) == 1) {
            findSeat(order.getSeatId()).release();
        }
    }

    @Transactional
    public void stopPaying(TicketOrder order, Instant before) {
        orders.stopPaying(order.getId(), before);
    }

    @Transactional(readOnly = true)
    public List<TicketOrder> findExpired() {
        return orders.findTop100ByStatusAndExpiresAtBefore(OrderStatus.PENDING, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<TicketOrder> findStuckPaying(Instant before) {
        return orders.findTop100ByStatusAndPayingAtBefore(OrderStatus.PAYING, before);
    }

    /** 결제를 시도한 적이 있는데 만료된 주문. 돈이 나갔는지 아직 확인하지 않았다. */
    @Transactional(readOnly = true)
    public List<TicketOrder> findExpiredAfterPaying(Instant before) {
        return orders.findTop100ByStatusAndPayingAtBefore(OrderStatus.EXPIRED, before);
    }

    @Transactional
    public void finishExpired(TicketOrder order) {
        orders.finishExpired(order.getId());
    }

    private VersionedSeat findSeat(Long seatId) {
        return seats.findById(seatId)
                .orElseThrow(() -> new NotFoundException("좌석을 찾을 수 없습니다: " + seatId));
    }
}
