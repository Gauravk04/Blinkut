package com.blinkut.contracts.order;

import com.blinkut.common.events.EventType;

public enum OrderEventType implements EventType {
    ORDER_CREATED,
    ORDER_CONFIRMED,
    ORDER_CANCELLED,
    ORDER_REFUNDED
}
