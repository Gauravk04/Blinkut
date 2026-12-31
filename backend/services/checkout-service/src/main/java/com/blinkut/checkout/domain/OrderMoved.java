package com.blinkut.checkout.domain;

import com.blinkut.contracts.order.OrderStatus;
import java.util.UUID;

/** An order was created (from is null) or changed state. */
record OrderMoved(UUID orderId, OrderStatus from, OrderStatus to) {}
