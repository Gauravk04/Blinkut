package com.blinkut.gateway;

import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** A token bucket per caller, kept in Redis so that all gateway instances share it. */
@Component
public class RateLimiter {
    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    /** Returns 0 when a token was taken, otherwise the milliseconds until the next one. */
    private static final DefaultRedisScript<Long> TAKE = new DefaultRedisScript<>("""
            local rate, burst = tonumber(ARGV[1]), tonumber(ARGV[2])
            local time = redis.call('TIME')
            local now = time[1] * 1000 + math.floor(time[2] / 1000)
            local bucket = redis.call('HMGET', KEYS[1], 'tokens', 'at')
            local tokens = tonumber(bucket[1]) or burst
            local at = tonumber(bucket[2]) or now
            tokens = math.min(burst, tokens + (now - at) * rate / 1000)
            local wait = 0
            if tokens >= 1 then
              tokens = tokens - 1
            else
              wait = math.ceil((1 - tokens) * 1000 / rate)
            end
            redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'at', now)
            redis.call('PEXPIRE', KEYS[1], math.ceil(burst * 1000 / rate) + 1000)
            return wait""", Long.class);

    private final StringRedisTemplate redis;
    private final GatewaySettings settings;

    RateLimiter(StringRedisTemplate redis, GatewaySettings settings) {
        this.redis = redis;
        this.settings = settings;
    }

    /** Zero when the request may proceed, otherwise how long the caller should wait. */
    public Duration tryAcquire(String caller) {
        try {
            Long wait = redis.execute(TAKE, List.of("ratelimit:" + caller),
                    Integer.toString(settings.requestsPerSecond()), Integer.toString(settings.burst()));
            return Duration.ofMillis(wait);
        } catch (DataAccessException e) {
            // Losing the limiter must not take the shop down; the backends still protect themselves.
            log.warn("Rate limiter unavailable, letting the request through", e);
            return Duration.ZERO;
        }
    }
}
