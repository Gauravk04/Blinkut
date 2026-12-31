package com.blinkut.storefront.client;

import com.blinkut.contracts.order.OrderStatus;
import java.util.Map;
import java.util.UUID;

/** What the website needs from inventory, checkout and catalog. */
public interface Backend {
    /** Units available per product in the store. */
    Map<String, Integer> available();

    /** Holds stock for the shopper and returns the reservation. */
    UUID reserve(String userId, String productId, int quantity);

    /** Gives a hold back. Safe to repeat. */
    void release(UUID reservationId);

    void setPrice(String productId, long unitPrice);

    /** Starts payment and returns the checkout order. The same key returns the same order. */
    UUID checkout(String userId, String idempotencyKey, UUID reservationId);

    OrderStatus status(String userId, UUID checkoutOrderId);
}
