package com.ticketinglab.common;

import com.ticketinglab.payment.OrderNotPayableException;
import com.ticketinglab.payment.PaymentGatewayException;
import com.ticketinglab.queue.NotAdmittedException;
import com.ticketinglab.reservation.SeatAlreadyReservedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    public ProblemDetail handleNotFound(NotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(OrderNotPayableException.class)
    public ProblemDetail handleNotPayable(OrderNotPayableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(PaymentGatewayException.class)
    public ProblemDetail handleGateway(PaymentGatewayException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    }

    @ExceptionHandler(NotAdmittedException.class)
    public ProblemDetail handleNotAdmitted(NotAdmittedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler(SeatAlreadyReservedException.class)
    public ProblemDetail handleAlreadyReserved(SeatAlreadyReservedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }
}
