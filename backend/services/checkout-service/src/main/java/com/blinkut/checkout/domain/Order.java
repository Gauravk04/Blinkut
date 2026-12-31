package com.blinkut.checkout.domain;

import com.blinkut.contracts.order.OrderStatus;
import java.time.Instant;
import java.util.UUID;

public record Order(
        UUID id,
        UUID reservationId,
        String userId,
        String storeId,
        String productId,
        int qty,
        long amount,
        OrderStatus status,
        boolean paymentRequested,
        Instant paymentDeadline,
        String correlationId) {}
