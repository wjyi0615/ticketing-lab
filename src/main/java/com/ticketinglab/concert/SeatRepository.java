package com.ticketinglab.concert;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findByConcertIdOrderById(Long concertId);

    // 좌석 행을 잠그면서 읽는다(SELECT ... FOR UPDATE 계열). 트랜잭션이 끝나면 풀린다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Seat s where s.id = :id")
    Optional<Seat> findByIdForUpdate(@Param("id") Long id);

    // 비어 있을 때만 예매로 바꾼다. 바뀐 행의 수(0 또는 1)를 돌려준다.
    @Modifying
    @Query("""
            update Seat s set s.status = com.ticketinglab.concert.SeatStatus.RESERVED
            where s.id = :id and s.status = com.ticketinglab.concert.SeatStatus.AVAILABLE
            """)
    int reserveIfAvailable(@Param("id") Long id);
}
