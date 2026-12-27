package com.blinkut.checkout.client;

import com.blinkut.contracts.payment.PaymentState;
import java.util.UUID;

/** The order ID is the provider's idempotency key, so repeating a call never charges twice. */
public interface PaymentProvider {
    void charge(UUID orderId, long amount);

    PaymentState state(UUID orderId);

    /**
     * Returns or voids the order's payment. Safe for an order that was never charged: a charge that
     * arrives later takes no money.
     */
    void refund(UUID orderId);
}
