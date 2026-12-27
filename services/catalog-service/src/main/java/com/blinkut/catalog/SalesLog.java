package com.blinkut.catalog;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Repository;

/**
 * Recent sales per product and store, one entry per unit, named after its order. An event that is
 * delivered again writes the same entries, so nothing is counted twice.
 */
@Repository
public class SalesLog {
    private final StringRedisTemplate redis;
    private final RestockProperties properties;

    SalesLog(StringRedisTemplate redis, RestockProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public void record(String storeId, String productId, UUID orderId, int qty, Instant at) {
        String key = key(storeId, productId);
        var units = IntStream.range(0, qty)
                .mapToObj(unit -> TypedTuple.of(orderId + ":" + unit, (double) at.toEpochMilli()))
                .collect(Collectors.toSet());
        redis.opsForZSet().add(key, units);
        redis.opsForZSet().removeRangeByScore(key, 0, windowStart());
        redis.expire(key, properties.window());
    }

    /** Units sold within the window. */
    public long sold(String storeId, String productId) {
        return redis.opsForZSet().count(key(storeId, productId), windowStart(), Double.MAX_VALUE);
    }

    private double windowStart() {
        return Instant.now().minus(properties.window()).toEpochMilli();
    }

    private static String key(String storeId, String productId) {
        return "sales:{" + storeId + "}:" + productId;
    }
}
