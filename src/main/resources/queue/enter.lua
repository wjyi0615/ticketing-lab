-- 줄 맨 뒤에 세운다. 번호표(seq)가 작을수록 앞이다.
-- KEYS: waiting, active, seen, seq / ARGV: token
local now = tonumber(redis.call('TIME')[1])
redis.call('ZADD', KEYS[1], redis.call('INCR', KEYS[4]), ARGV[1])
redis.call('ZADD', KEYS[3], now, ARGV[1])
return 1
