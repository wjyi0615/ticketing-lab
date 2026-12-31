-- 줄이나 입장 상태에서 뺀다. KEYS: waiting, active, seen, seq / ARGV: token
redis.call('ZREM', KEYS[1], ARGV[1])
redis.call('ZREM', KEYS[2], ARGV[1])
redis.call('ZREM', KEYS[3], ARGV[1])
return 1
