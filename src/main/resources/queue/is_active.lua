-- 지금 입장한 상태인지 확인한다. KEYS: waiting, active, seen, seq / ARGV: token
local expires = redis.call('ZSCORE', KEYS[2], ARGV[1])
if expires and tonumber(expires) > tonumber(redis.call('TIME')[1]) then
    return 1
end
return 0
