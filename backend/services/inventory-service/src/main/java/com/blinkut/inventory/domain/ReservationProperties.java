package com.blinkut.inventory.domain;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("blinkut.reservation")
public record ReservationProperties(
        @DefaultValue("5m") Duration ttl,
        @DefaultValue("500") int expiryBatchSize) {}
