package com.ticketinglab.concert;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * 낙관적 락 실험용 좌석. Seat과 같은 seat 테이블을 쓴다.
 *
 * Seat에 @Version을 붙이면 락 없는 방식까지 버전 검증을 받아 비교할 수 없어서 따로 둔다.
 * 실제 서비스라면 Seat에 바로 붙이면 된다.
 */
@Entity
@Table(name = "seat")
public class VersionedSeat {

    @Id
    private Long id;

    @Enumerated(EnumType.STRING)
    private SeatStatus status;

    // 저장할 때 JPA가 "where id = ? and version = ?"로 검증하고 1 올린다.
    @Version
    private Long version;

    protected VersionedSeat() {
    }

    public boolean isAvailable() {
        return status == SeatStatus.AVAILABLE;
    }

    public void reserve() {
        this.status = SeatStatus.RESERVED;
    }

    // 결제하는 동안 잡아둔다.
    public void hold() {
        this.status = SeatStatus.HELD;
    }

    public void release() {
        this.status = SeatStatus.AVAILABLE;
    }
}
