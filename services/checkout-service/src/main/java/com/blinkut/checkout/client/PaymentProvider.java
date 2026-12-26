package com.blinkut.checkout.client;

import com.blinkut.contracts.payment.PaymentState;
import java.util.UUID;

/** The order ID is the provider's idempotency key, so repeating a call never charges twice. */
public interface PaymentProvider {
    void charge(UUID orderId, long amount);

    PaymentState state(UUID orderId);

    void refund(UUID orderId);
}
