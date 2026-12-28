-- 비어 있을 때만 공연 1개와 좌석 100개(A-1 ~ J-10)를 넣는다.
INSERT INTO concert (title, starts_at)
SELECT '동아리 정기 공연', TIMESTAMPTZ '2027-03-20 18:00:00+09'
WHERE NOT EXISTS (SELECT 1 FROM concert);

INSERT INTO seat (concert_id, seat_number, status)
SELECT c.id, chr(64 + r) || '-' || n, 'AVAILABLE'
FROM (SELECT min(id) AS id FROM concert) c,
     generate_series(1, 10) r,
     generate_series(1, 10) n
WHERE NOT EXISTS (SELECT 1 FROM seat)
ORDER BY r, n;
