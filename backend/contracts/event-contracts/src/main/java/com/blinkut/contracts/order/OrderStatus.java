package com.blinkut.contracts.order;

public enum OrderStatus {
    PENDING_PAYMENT,
    CONFIRMING,
    CONFIRMED,
    CANCELLING,
    CANCELLED,
    REFUNDING,
    REFUNDED
}
