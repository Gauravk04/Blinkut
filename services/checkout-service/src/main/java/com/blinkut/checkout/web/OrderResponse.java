package com.blinkut.checkout.web;

import com.blinkut.checkout.domain.Order;
import com.blinkut.contracts.order.OrderStatus;
import java.util.UUID;

record OrderResponse(
        UUID id, OrderStatus status, UUID reservationId, String storeId, String productId, int qty, long amount) {
    static OrderResponse of(Order o) {
        return new OrderResponse(
                o.id(), o.status(), o.reservationId(), o.storeId(), o.productId(), o.qty(), o.amount());
    }
}
