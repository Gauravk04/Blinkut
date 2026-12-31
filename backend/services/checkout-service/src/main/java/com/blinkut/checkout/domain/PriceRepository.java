package com.blinkut.checkout.domain;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Unit prices, set by the service that sells the product. */
@Repository
public class PriceRepository {
    private final JdbcClient jdbc;

    PriceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Sets or replaces a product's price. */
    public void set(String productId, long unitPrice) {
        jdbc.sql("""
                        INSERT INTO price (product_id, unit_price) VALUES (:product, :price)
                        ON CONFLICT (product_id) DO UPDATE SET unit_price = :price""")
                .param("product", productId)
                .param("price", unitPrice)
                .update();
    }

    Optional<Long> find(String productId) {
        return jdbc.sql("SELECT unit_price FROM price WHERE product_id = :product")
                .param("product", productId)
                .query(Long.class)
                .optional();
    }
}
