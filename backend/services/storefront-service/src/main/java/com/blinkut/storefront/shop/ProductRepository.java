package com.blinkut.storefront.shop;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The products the website sells. */
@Repository
public class ProductRepository {
    private final JdbcClient jdbc;

    ProductRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The products in the large story at the top of the page, in order. */
    public List<Product> featured() {
        return jdbc.sql("SELECT * FROM product WHERE featured_rank IS NOT NULL ORDER BY featured_rank")
                .query(ProductRepository::map).list();
    }

    public List<Product> popular() {
        return jdbc.sql("SELECT * FROM product WHERE popular_rank IS NOT NULL ORDER BY popular_rank")
                .query(ProductRepository::map).list();
    }

    Optional<Product> find(String id) {
        return jdbc.sql("SELECT * FROM product WHERE id = :id")
                .param("id", id).query(ProductRepository::map).optional();
    }

    private static Product map(ResultSet rs, int row) throws SQLException {
        return new Product(rs.getString("id"), rs.getString("name"), rs.getString("short_name"),
                rs.getString("description"), rs.getLong("price_paise"), rs.getString("unit"),
                rs.getString("image_url"), rs.getString("theme"), rs.getString("model"),
                rs.getString("display_word"), rs.getInt("max_per_order"));
    }
}
