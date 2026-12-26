package com.blinkut.contracts.payment;

import com.blinkut.common.events.EventType;

public enum PaymentEventType implements EventType {
    PAYMENT_SUCCEEDED,
    PAYMENT_FAILED
}
