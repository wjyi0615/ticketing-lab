package com.ticketinglab.concert;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VersionedSeatRepository extends JpaRepository<VersionedSeat, Long> {
}
