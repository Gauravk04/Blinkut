package com.blinkut.checkout.domain;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * unitPrice (paise) is a flat placeholder until the catalog holds product prices. concurrency is how
 * many orders the saga works on at once; keep it below the database pool size, so that background
 * work always leaves connections for requests.
 */
@ConfigurationProperties("blinkut.checkout")
public record CheckoutProperties(
        @DefaultValue("60s") Duration paymentTimeout,
        @DefaultValue("30s") Duration holdMargin,
        @DefaultValue("2s") Duration retryDelay,
        @DefaultValue("100") int batchSize,
        @DefaultValue("10") int concurrency,
        @DefaultValue("10000") long unitPrice,
        @DefaultValue("http://localhost:8081") String inventoryUrl,
        @DefaultValue("http://localhost:8083") String paymentUrl,
        @DefaultValue("2s") Duration callTimeout,
        String webhookSecret,
        @DefaultValue("5m") Duration webhookTolerance) {}
