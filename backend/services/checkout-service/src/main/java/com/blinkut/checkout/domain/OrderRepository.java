package com.blinkut.checkout.domain;

import com.blinkut.contracts.order.OrderStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {
    private static final List<String> UNFINISHED = List.of(
            OrderStatus.PENDING_PAYMENT.name(), OrderStatus.CONFIRMING.name(),
            OrderStatus.CANCELLING.name(), OrderStatus.REFUNDING.name());

    private final JdbcClient jdbc;

    OrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Order> find(UUID id) {
        return jdbc.sql("SELECT * FROM orders WHERE id = :id")
                .param("id", id).query(OrderRepository::map).optional();
    }

    Optional<Order> findByReservation(UUID reservationId) {
        return jdbc.sql("SELECT * FROM orders WHERE reservation_id = :id")
                .param("id", reservationId).query(OrderRepository::map).optional();
    }

    /** Locks the row, so a webhook and the saga cannot change the order at the same time. */
    Optional<Order> lock(UUID id) {
        return jdbc.sql("SELECT * FROM orders WHERE id = :id FOR UPDATE")
                .param("id", id).query(OrderRepository::map).optional();
    }

    /** Empty when the reservation already has an order. */
    Optional<Order> insert(UUID id, UUID reservationId, String userId, String storeId, String productId,
            int qty, long amount, Duration paymentTimeout, String correlationId) {
        return jdbc.sql("""
                        INSERT INTO orders (id, reservation_id, user_id, store_id, product_id, qty, amount,
                                            status, payment_deadline, correlation_id)
                        VALUES (:id, :reservation, :user, :store, :product, :qty, :amount, :status,
                                now() + make_interval(secs => :timeout), :correlation)
                        ON CONFLICT (reservation_id) DO NOTHING
                        RETURNING *""")
                .param("id", id)
                .param("reservation", reservationId)
                .param("user", userId)
                .param("store", storeId)
                .param("product", productId)
                .param("qty", qty)
                .param("amount", amount)
                .param("status", OrderStatus.PENDING_PAYMENT.name())
                .param("timeout", paymentTimeout.toMillis() / 1000.0)
                .param("correlation", correlationId)
                .query(OrderRepository::map)
                .optional();
    }

    /** Next look at this order is at the deadline, unless a webhook has already moved it on. */
    void markPaymentRequested(UUID id) {
        jdbc.sql("""
                        UPDATE orders SET payment_requested = true, next_attempt_at = payment_deadline
                         WHERE id = :id AND status = :status""")
                .param("id", id)
                .param("status", OrderStatus.PENDING_PAYMENT.name())
                .update();
    }

    void dueNow(UUID id) {
        jdbc.sql("UPDATE orders SET next_attempt_at = now() WHERE id = :id").param("id", id).update();
    }

    /** Takes an order to work on. If the work fails, it becomes due again after the delay. */
    boolean claim(UUID id, Duration retryDelay) {
        return jdbc.sql("""
                        UPDATE orders SET next_attempt_at = now() + make_interval(secs => :delay)
                         WHERE id = :id AND next_attempt_at <= now()""")
                .param("id", id)
                .param("delay", retryDelay.toMillis() / 1000.0)
                .update() == 1;
    }

    List<UUID> claimDue(int limit, Duration retryDelay) {
        return jdbc.sql("""
                        UPDATE orders SET next_attempt_at = now() + make_interval(secs => :delay)
                         WHERE id IN (SELECT id FROM orders
                                       WHERE status IN (:unfinished) AND next_attempt_at <= now()
                                       ORDER BY next_attempt_at LIMIT :limit
                                         FOR UPDATE SKIP LOCKED)
                        RETURNING id""")
                .param("delay", retryDelay.toMillis() / 1000.0)
                .param("unfinished", UNFINISHED)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    private static Order map(ResultSet rs, int row) throws SQLException {
        return new Order(
                rs.getObject("id", UUID.class),
                rs.getObject("reservation_id", UUID.class),
                rs.getString("user_id"),
                rs.getString("store_id"),
                rs.getString("product_id"),
                rs.getInt("qty"),
                rs.getLong("amount"),
                OrderStatus.valueOf(rs.getString("status")),
                rs.getBoolean("payment_requested"),
                rs.getTimestamp("payment_deadline").toInstant(),
                rs.getString("correlation_id"));
    }
}
