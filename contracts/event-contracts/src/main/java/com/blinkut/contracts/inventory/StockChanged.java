package com.blinkut.contracts.inventory;

import java.util.UUID;

/** Payload of every inventory event. reservationId and userId are null for STOCK_SEEDED. */
public record StockChanged(
        String storeId,
        String productId,
        UUID reservationId,
        String userId,
        int qty,
        int available,
        long version) {}
