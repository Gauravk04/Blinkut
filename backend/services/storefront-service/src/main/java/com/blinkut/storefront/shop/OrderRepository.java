package com.blinkut.storefront.shop;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Website orders and how far each of their lines has got. */
@Repository
public class OrderRepository {
    record Placed(UUID id, UUID basketId, boolean submitted) {}

    record Line(String productId, String name, int quantity, long unitPrice,
            UUID reservationId, UUID checkoutOrderId, boolean failed) {}

    private final JdbcClient jdbc;

    OrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean belongsTo(UUID id, String userId) {
        return jdbc.sql("SELECT count(*) FROM web_order WHERE id = :id AND user_id = :user")
                .param("id", id).param("user", userId).query(Integer.class).single() == 1;
    }

    Optional<Placed> findByKey(String userId, String key) {
        return jdbc.sql("SELECT * FROM web_order WHERE user_id = :user AND idem_key = :key")
                .param("user", userId).param("key", key).query(OrderRepository::placed).optional();
    }

    /** Claims the key and copies the basket's lines. Empty when another request holds the key. */
    @Transactional
    Optional<UUID> claim(String userId, String key, UUID basketId, String addressId,
            List<BasketService.Item> items, Duration lease) {
        UUID id = UUID.randomUUID();
        int added = jdbc.sql("""
                        INSERT INTO web_order (id, user_id, idem_key, basket_id, address_id, lease_until)
                        VALUES (:id, :user, :key, :basket, :address, now() + make_interval(secs => :lease))
                        ON CONFLICT (user_id, idem_key) DO NOTHING""")
                .param("id", id).param("user", userId).param("key", key).param("basket", basketId)
                .param("address", addressId).param("lease", lease.toSeconds())
                .update();
        if (added == 0) {
            return Optional.empty();
        }
        for (BasketService.Item item : items) { // a basket holds a handful of lines
            jdbc.sql("""
                            INSERT INTO web_order_line (order_id, product_id, name, quantity, unit_price)
                            VALUES (:order, :product, :name, :quantity, :price)""")
                    .param("order", id).param("product", item.productId()).param("name", item.name())
                    .param("quantity", item.quantity()).param("price", item.unitPrice())
                    .update();
        }
        return Optional.of(id);
    }

    /** True when an unfinished order was free to be taken up again. */
    boolean takeLease(UUID id, Duration lease) {
        return jdbc.sql("""
                        UPDATE web_order SET lease_until = now() + make_interval(secs => :lease)
                        WHERE id = :id AND NOT submitted AND lease_until < now()""")
                .param("id", id).param("lease", lease.toSeconds())
                .update() == 1;
    }

    void endLease(UUID id) {
        jdbc.sql("UPDATE web_order SET lease_until = now() - interval '1 second' WHERE id = :id")
                .param("id", id).update();
    }

    List<Line> lines(UUID orderId) {
        return jdbc.sql("SELECT * FROM web_order_line WHERE order_id = :id ORDER BY product_id")
                .param("id", orderId).query(OrderRepository::line).list();
    }

    void reserved(UUID orderId, String productId, UUID reservationId) {
        jdbc.sql("UPDATE web_order_line SET reservation_id = :value WHERE order_id = :order AND product_id = :product")
                .param("value", reservationId).param("order", orderId).param("product", productId).update();
    }

    void checkedOut(UUID orderId, String productId, UUID checkoutOrderId) {
        jdbc.sql("UPDATE web_order_line SET checkout_order_id = :value WHERE order_id = :order AND product_id = :product")
                .param("value", checkoutOrderId).param("order", orderId).param("product", productId).update();
    }

    void failed(UUID orderId, String productId) {
        jdbc.sql("UPDATE web_order_line SET failed = true WHERE order_id = :order AND product_id = :product")
                .param("order", orderId).param("product", productId).update();
    }

    void submitted(UUID id) {
        jdbc.sql("UPDATE web_order SET submitted = true WHERE id = :id").param("id", id).update();
    }

    /** Forgets an order that never reached checkout, so its key can be used again. */
    void abandon(UUID id) {
        jdbc.sql("DELETE FROM web_order WHERE id = :id AND NOT submitted").param("id", id).update();
    }

    private static Placed placed(ResultSet rs, int row) throws SQLException {
        return new Placed(rs.getObject("id", UUID.class),
                rs.getObject("basket_id", UUID.class), rs.getBoolean("submitted"));
    }

    private static Line line(ResultSet rs, int row) throws SQLException {
        return new Line(rs.getString("product_id"), rs.getString("name"), rs.getInt("quantity"),
                rs.getLong("unit_price"), rs.getObject("reservation_id", UUID.class),
                rs.getObject("checkout_order_id", UUID.class), rs.getBoolean("failed"));
    }
}
