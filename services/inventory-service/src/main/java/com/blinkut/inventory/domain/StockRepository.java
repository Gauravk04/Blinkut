package com.blinkut.inventory.domain;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * All stock changes are single SQL statements that check and write together. Postgres locks the
 * row for the update, so concurrent callers queue on it and each sees the latest quantity.
 */
@Repository
public class StockRepository {
    private static final String RETURNING = " RETURNING on_hand - reserved AS available, version";

    private final JdbcClient jdbc;

    StockRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Empty when there is not enough stock (or no such product). */
    Optional<StockLevel> hold(StockKey key, int qty) {
        return change(key, qty, """
                UPDATE stock SET reserved = reserved + :qty, version = version + 1
                 WHERE store_id = :store AND product_id = :product AND on_hand - reserved >= :qty""");
    }

    /** The held units leave the shelf. */
    StockLevel consume(StockKey key, int qty) {
        return change(key, qty, """
                UPDATE stock SET on_hand = on_hand - :qty, reserved = reserved - :qty, version = version + 1
                 WHERE store_id = :store AND product_id = :product""").orElseThrow();
    }

    /** Sells units that are not held, for a payment that arrived after the hold expired. */
    Optional<StockLevel> sell(StockKey key, int qty) {
        return change(key, qty, """
                UPDATE stock SET on_hand = on_hand - :qty, version = version + 1
                 WHERE store_id = :store AND product_id = :product AND on_hand - reserved >= :qty""");
    }

    /** The held units become available again. */
    StockLevel giveBack(StockKey key, int qty) {
        return change(key, qty, """
                UPDATE stock SET reserved = reserved - :qty, version = version + 1
                 WHERE store_id = :store AND product_id = :product""").orElseThrow();
    }

    /** Sets the stock and clears holds. version keeps growing so read models accept the new value. */
    StockLevel seed(StockKey key, int onHand) {
        return change(key, onHand, """
                INSERT INTO stock (store_id, product_id, on_hand) VALUES (:store, :product, :qty)
                ON CONFLICT (store_id, product_id)
                DO UPDATE SET on_hand = :qty, reserved = 0, version = stock.version + 1""").orElseThrow();
    }

    void lock(StockKey key) {
        jdbc.sql("SELECT 1 FROM stock WHERE store_id = :store AND product_id = :product FOR UPDATE")
                .param("store", key.storeId())
                .param("product", key.productId())
                .query(Integer.class)
                .optional();
    }

    boolean exists(StockKey key) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM stock WHERE store_id = :store AND product_id = :product)")
                .param("store", key.storeId())
                .param("product", key.productId())
                .query(Boolean.class)
                .single();
    }

    private Optional<StockLevel> change(StockKey key, int qty, String sql) {
        return jdbc.sql(sql + RETURNING)
                .param("store", key.storeId())
                .param("product", key.productId())
                .param("qty", qty)
                .query(StockLevel.class)
                .optional();
    }
}
