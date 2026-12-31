package com.blinkut.storefront.shop;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.storefront.client.Backend;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Baskets, each reachable only by the shopper who made it. A basket holds no stock. */
@Service
public class BasketService {
    record Item(String productId, String name, long unitPrice, int quantity) {}

    private final JdbcClient jdbc;
    private final ProductRepository products;
    private final Backend backend;

    BasketService(JdbcClient jdbc, ProductRepository products, Backend backend) {
        this.jdbc = jdbc;
        this.products = products;
        this.backend = backend;
    }

    public Basket create(String userId) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO basket (id, user_id) VALUES (:id, :user)")
                .param("id", id).param("user", userId).update();
        return new Basket(id, List.of(), 0);
    }

    public Basket get(String userId, UUID basketId) {
        List<Item> items = items(userId, basketId);
        return new Basket(basketId,
                items.stream().map(i -> new Basket.Line(i.productId(), i.quantity())).toList(),
                items.stream().mapToLong(i -> i.unitPrice() * i.quantity()).sum());
    }

    /** Sets how many of a product the basket holds; 0 removes it. More than is in stock is refused. */
    public Basket setQuantity(String userId, UUID basketId, String productId, int quantity) {
        requireOwn(userId, basketId);
        Product product = products.find(productId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (quantity > product.maxPerOrder()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "You can order up to " + product.maxPerOrder() + " of " + product.name() + ".");
        }
        if (quantity > quantityOf(basketId, productId)) {
            requireStock(product, quantity);
        }
        if (quantity == 0) {
            jdbc.sql("DELETE FROM basket_line WHERE basket_id = :basket AND product_id = :product")
                    .param("basket", basketId).param("product", productId).update();
        } else {
            jdbc.sql("""
                            INSERT INTO basket_line (basket_id, product_id, quantity)
                            VALUES (:basket, :product, :quantity)
                            ON CONFLICT (basket_id, product_id) DO UPDATE SET quantity = :quantity""")
                    .param("basket", basketId).param("product", productId).param("quantity", quantity).update();
        }
        return get(userId, basketId);
    }

    /** The lines with their current names and prices; not found if the basket is someone else's. */
    List<Item> items(String userId, UUID basketId) {
        requireOwn(userId, basketId);
        return jdbc.sql("""
                        SELECT p.id AS product_id, p.name, p.price_paise AS unit_price, l.quantity
                        FROM basket_line l JOIN product p ON p.id = l.product_id
                        WHERE l.basket_id = :basket ORDER BY l.added_at""")
                .param("basket", basketId)
                .query(Item.class).list();
    }

    void delete(UUID basketId) {
        jdbc.sql("DELETE FROM basket WHERE id = :id").param("id", basketId).update();
    }

    private void requireOwn(String userId, UUID basketId) {
        jdbc.sql("SELECT id FROM basket WHERE id = :id AND user_id = :user")
                .param("id", basketId).param("user", userId)
                .query(UUID.class).optional()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "That basket is no longer available."));
    }

    private int quantityOf(UUID basketId, String productId) {
        return jdbc.sql("SELECT quantity FROM basket_line WHERE basket_id = :basket AND product_id = :product")
                .param("basket", basketId).param("product", productId)
                .query(Integer.class).optional().orElse(0);
    }

    private void requireStock(Product product, int quantity) {
        int left = backend.available().getOrDefault(product.id(), 0);
        if (left < quantity) {
            throw new ApiException(ErrorCode.SOLD_OUT, left == 0
                    ? product.name() + " just sold out."
                    : "Only " + left + " of " + product.name() + " left.");
        }
    }
}
