package com.blinkut.contracts.inventory;

import com.blinkut.common.events.EventType;

public enum InventoryEventType implements EventType {
    STOCK_SEEDED,
    STOCK_RESERVED,
    RESERVATION_CONFIRMED,
    RESERVATION_RELEASED,
    RESERVATION_EXPIRED
}
