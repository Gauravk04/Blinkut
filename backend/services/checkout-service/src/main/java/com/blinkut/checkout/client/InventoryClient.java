package com.blinkut.checkout.client;

import java.time.Duration;
import java.util.UUID;

public interface InventoryClient {
    record Hold(String storeId, String productId, int qty) {}

    /** Keeps the user's reservation alive. Fails with NOT_FOUND, INVALID_STATE or UNAVAILABLE. */
    Hold hold(UUID reservationId, String userId, Duration atLeast);

    /** False when the stock can no longer be given to this reservation. */
    boolean confirm(UUID reservationId);

    void release(UUID reservationId);
}
