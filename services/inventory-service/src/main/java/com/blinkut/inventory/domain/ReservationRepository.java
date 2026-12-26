package com.blinkut.inventory.domain;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ReservationRepository {
    private final JdbcClient jdbc;

    ReservationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The expiry time comes from the database clock, which is also the clock that expires it. */
    Reservation insert(UUID id, StockKey stock, String userId, int qty, Duration ttl) {
        return jdbc.sql("""
                        INSERT INTO reservation (id, store_id, product_id, user_id, qty, status, expires_at)
                        VALUES (:id, :store, :product, :user, :qty, :status,
                                now() + make_interval(secs => :ttl))
                        RETURNING *""")
                .param("id", id)
                .param("store", stock.storeId())
                .param("product", stock.productId())
                .param("user", userId)
                .param("qty", qty)
                .param("status", ReservationStatus.HELD.name())
                .param("ttl", ttl.toMillis() / 1000.0)
                .query(ReservationRepository::map)
                .single();
    }

    public Optional<Reservation> find(UUID id) {
        return jdbc.sql("SELECT * FROM reservation WHERE id = :id")
                .param("id", id)
                .query(ReservationRepository::map)
                .optional();
    }

    List<UUID> findExpired(int limit) {
        return jdbc.sql("""
                        SELECT id FROM reservation WHERE status = :status AND expires_at < now()
                         ORDER BY expires_at LIMIT :limit""")
                .param("status", ReservationStatus.HELD.name())
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    void deleteFor(StockKey stock) {
        jdbc.sql("DELETE FROM reservation WHERE store_id = :store AND product_id = :product")
                .param("store", stock.storeId())
                .param("product", stock.productId())
                .update();
    }

    private static Reservation map(ResultSet rs, int row) throws SQLException {
        return new Reservation(
                rs.getObject("id", UUID.class),
                new StockKey(rs.getString("store_id"), rs.getString("product_id")),
                rs.getString("user_id"),
                rs.getInt("qty"),
                ReservationStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("expires_at").toInstant());
    }
}
