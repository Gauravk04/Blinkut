package com.blinkut.contracts.order;

import java.util.UUID;

/** Payload of every order event. amount is in paise. */
public record OrderChanged(
        UUID orderId,
        UUID reservationId,
        String userId,
        String storeId,
        String productId,
        int qty,
        long amount,
        OrderStatus status) {}
