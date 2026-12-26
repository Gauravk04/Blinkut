package com.blinkut.contracts.payment;

import java.util.UUID;

/** Body of POST /api/payments/webhook, and payload of payment events. amount is in paise. */
public record PaymentWebhook(String eventId, PaymentOutcome type, UUID orderId, Long amount) {}
