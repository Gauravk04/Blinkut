package com.blinkut.paymentmock;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Rates are between 0 and 1. The webhook address is fixed here, never taken from a request. */
@ConfigurationProperties("blinkut.payment-mock")
public record MockProperties(
        @DefaultValue("http://localhost:8082/api/payments/webhook") String webhookUrl,
        String webhookSecret,
        @DefaultValue("200ms") Duration minDelay,
        @DefaultValue("2s") Duration maxDelay,
        @DefaultValue("0.1") double failureRate,
        @DefaultValue("0.1") double duplicateRate,
        @DefaultValue("0.02") double lostWebhookRate,
        @DefaultValue("5") int deliveryAttempts) {}
