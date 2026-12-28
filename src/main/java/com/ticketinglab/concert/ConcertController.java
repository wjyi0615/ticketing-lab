package com.ticketinglab.concert;

import com.ticketinglab.common.NotFoundException;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/concerts")
public class ConcertController {

    private final ConcertRepository concertRepository;
    private final SeatRepository seatRepository;

    public ConcertController(ConcertRepository concertRepository, SeatRepository seatRepository) {
        this.concertRepository = concertRepository;
        this.seatRepository = seatRepository;
    }

    @GetMapping
    public List<ConcertResponse> concerts() {
        return concertRepository.findAll().stream()
                .map(c -> new ConcertResponse(c.getId(), c.getTitle(), c.getStartsAt()))
                .toList();
    }

    @GetMapping("/{concertId}/seats")
    public List<SeatResponse> seats(@PathVariable("concertId") Long concertId) {
        if (!concertRepository.existsById(concertId)) {
            throw new NotFoundException("공연을 찾을 수 없습니다: " + concertId);
        }
        return seatRepository.findByConcertIdOrderById(concertId).stream()
                .map(s -> new SeatResponse(s.getId(), s.getSeatNumber(), s.getStatus()))
                .toList();
    }

    public record ConcertResponse(Long id, String title, Instant startsAt) {
    }

    public record SeatResponse(Long id, String seatNumber, SeatStatus status) {
    }
}
