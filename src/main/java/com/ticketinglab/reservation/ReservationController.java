package com.ticketinglab.reservation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse reserve(@Valid @RequestBody ReservationRequest request) {
        Reservation reservation = reservationService.reserve(request.seatId(), request.userId());
        return new ReservationResponse(reservation.getId(), reservation.getSeatId(), reservation.getUserId());
    }

    // 로그인은 범위 밖이라 userId를 요청으로 받는다.
    public record ReservationRequest(@NotNull Long seatId, @NotNull Long userId) {
    }

    public record ReservationResponse(Long id, Long seatId, Long userId) {
    }
}
