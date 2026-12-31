package com.blinkut.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Backend addresses and limits. */
@ConfigurationProperties("blinkut.gateway")
public record GatewaySettings(
        @DefaultValue("http://localhost:8081") String inventoryUrl,
        @DefaultValue("http://localhost:8082") String checkoutUrl,
        @DefaultValue("http://localhost:8084") String catalogUrl,
        @DefaultValue("http://localhost:8087") String storefrontUrl,
        @DefaultValue("10") int requestsPerSecond,
        @DefaultValue("20") int burst,
        @DefaultValue("200") int maxConcurrentPerBackend) {}
