package com.blinkut.inventory.web;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.inventory.domain.StockKey;
import com.blinkut.inventory.domain.StockReturned;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Stands in front of the database for reservations. It can only turn requests away, never approve
 * a sale: the database decides that. So if Redis is unavailable, requests simply pass.
 */
@Component
public class AdmissionGate {
    private static final Logger log = LoggerFactory.getLogger(AdmissionGate.class);
    private static final String QUEUE_POSITION = "X-Queue-Position";

    /**
     * A first-come waiting room. Each arrival gets a ticket; tickets are served at a fixed rate,
     * with up to one second's worth let straight in when the product is quiet. Returns the caller's
     * place in the queue, or 0 when admitted.
     */
    private static final DefaultRedisScript<Long> ENTER = new DefaultRedisScript<>("""
            local rate, ttl = tonumber(ARGV[1]), tonumber(ARGV[2])
            local time = redis.call('TIME')
            local now = time[1] * 1000 + math.floor(time[2] / 1000)
            local room = redis.call('HMGET', KEYS[1], 'issued', 'serving', 'at')
            local issued = tonumber(room[1]) or 0
            local serving = tonumber(room[2]) or rate
            local at = tonumber(room[3]) or now
            serving = math.min(serving + (now - at) * rate / 1000, issued + rate)
            local ticket = tonumber(redis.call('GET', KEYS[2]))
            if not ticket then
              issued = issued + 1
              ticket = issued
            end
            redis.call('HSET', KEYS[1], 'issued', issued, 'serving', tostring(serving), 'at', now)
            redis.call('PEXPIRE', KEYS[1], ttl)
            if ticket <= serving then
              redis.call('DEL', KEYS[2])
              return 0
            end
            redis.call('SET', KEYS[2], ticket, 'PX', ttl)
            return math.ceil(ticket - serving)""", Long.class);

    private final StringRedisTemplate redis;
    private final AdmissionProperties properties;

    AdmissionGate(StringRedisTemplate redis, AdmissionProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    /** Fails with SOLD_OUT, or with OVERLOADED and the caller's place in the queue. */
    public void admit(StockKey stock, String userId) {
        long position;
        try {
            if (redis.hasKey(soldOutKey(stock))) {
                throw new ApiException(ErrorCode.SOLD_OUT);
            }
            position = redis.execute(ENTER, List.of(roomKey(stock), roomKey(stock) + ":" + userId),
                    Integer.toString(properties.admissionsPerSecond()),
                    Long.toString(properties.ticketTtl().toMillis()));
        } catch (DataAccessException e) {
            log.warn("Admission checks unavailable, letting the request through", e);
            return;
        }
        if (position > 0) {
            var wait = Duration.ofSeconds(Math.ceilDiv(position, properties.admissionsPerSecond()));
            throw new ApiException(ErrorCode.OVERLOADED, wait, Map.of(QUEUE_POSITION, Long.toString(position)));
        }
    }

    /** Remembers for a moment that there is nothing left, to spare the database. */
    public void markSoldOut(StockKey stock) {
        try {
            redis.opsForValue().set(soldOutKey(stock), "", properties.soldOutTtl());
        } catch (DataAccessException e) {
            log.warn("Could not mark {} as sold out", stock, e);
        }
    }

    /** Runs after the commit, so the marker is not set again from the old stock level. */
    @TransactionalEventListener
    void onStockReturned(StockReturned event) {
        try {
            redis.delete(soldOutKey(event.stock()));
        } catch (DataAccessException e) {
            log.warn("Could not clear the sold-out marker for {}, it expires by itself", event.stock(), e);
        }
    }

    private static String soldOutKey(StockKey stock) {
        return "soldout:{" + stock.storeId() + ":" + stock.productId() + "}";
    }

    private static String roomKey(StockKey stock) {
        return "room:{" + stock.storeId() + ":" + stock.productId() + "}";
    }
}
