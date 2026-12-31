package com.blinkut.catalog;

import com.blinkut.contracts.inventory.StockChanged;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

/** Available stock per store, kept in Redis. */
@Repository
public class CatalogReadModel {
    /** Compare and write in one step, so an older event can never overwrite a newer one. */
    private static final DefaultRedisScript<Long> APPLY_IF_NEWER = new DefaultRedisScript<>("""
            local current = tonumber(redis.call('HGET', KEYS[1], ARGV[1]) or '0')
            if tonumber(ARGV[2]) > current then
              redis.call('HSET', KEYS[1], ARGV[1], ARGV[2])
              redis.call('HSET', KEYS[2], ARGV[1], ARGV[3])
              return 1
            end
            return 0""", Long.class);

    /** One product as shown to shoppers. */
    public record ProductStock(String productId, int available) {}

    private final StringRedisTemplate redis;

    CatalogReadModel(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Applies a stock event; false for repeats and out-of-date events, which change nothing. */
    public boolean apply(StockChanged change) {
        Long applied = redis.execute(APPLY_IF_NEWER,
                List.of(versionKey(change.storeId()), availableKey(change.storeId())),
                change.productId(), Long.toString(change.version()), Integer.toString(change.available()));
        return applied == 1;
    }

    /** The store's products, ordered by ID. */
    public List<ProductStock> products(String storeId) {
        return redis.<String, String>opsForHash().entries(availableKey(storeId)).entrySet().stream()
                .map(e -> new ProductStock(e.getKey(), Integer.parseInt(e.getValue())))
                .sorted(Comparator.comparing(ProductStock::productId))
                .toList();
    }

    static String availableKey(String storeId) {
        return "catalog:{" + storeId + "}:available";
    }

    static String versionKey(String storeId) {
        return "catalog:{" + storeId + "}:version";
    }
}
