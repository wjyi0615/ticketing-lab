-- 내 차례인지 확인하고, 빈자리가 있으면 들여보낸다.
-- 스크립트는 Redis에서 한 번에 하나씩 실행되므로 앱 서버가 여러 대여도 정원을 넘지 않는다.
-- KEYS: waiting, active, seen, seq / ARGV: token, 정원, 입장 유지 시간(초), 대기 유지 시간(초)
-- 반환: 0 = 입장, 1 이상 = 내 순번, -1 = 없는 번호표
local token = ARGV[1]
local now = tonumber(redis.call('TIME')[1])

-- 입장 시간이 끝난 사람과, 한동안 확인하러 오지 않은 대기자를 뺀다.
redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', now)
for _, gone in ipairs(redis.call('ZRANGEBYSCORE', KEYS[3], '-inf', now - tonumber(ARGV[4]), 'LIMIT', 0, 100)) do
    redis.call('ZREM', KEYS[1], gone)
    redis.call('ZREM', KEYS[3], gone)
end

if redis.call('ZSCORE', KEYS[2], token) then
    return 0
end
local ahead = redis.call('ZRANK', KEYS[1], token)
if not ahead then
    return -1
end

if ahead < tonumber(ARGV[2]) - redis.call('ZCARD', KEYS[2]) then
    redis.call('ZREM', KEYS[1], token)
    redis.call('ZREM', KEYS[3], token)
    redis.call('ZADD', KEYS[2], now + tonumber(ARGV[3]), token)
    return 0
end
redis.call('ZADD', KEYS[3], now, token)
return ahead + 1
