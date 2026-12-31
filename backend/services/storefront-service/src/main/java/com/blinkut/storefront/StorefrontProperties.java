package com.blinkut.storefront;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** storeId is the store the website sells from. placingLease is how long one request may take to order. */
@ConfigurationProperties("blinkut.storefront")
public record StorefrontProperties(
        @DefaultValue("http://localhost:8081") String inventoryUrl,
        @DefaultValue("http://localhost:8082") String checkoutUrl,
        @DefaultValue("http://localhost:8084") String catalogUrl,
        @DefaultValue("web") String storeId,
        @DefaultValue("2s") Duration callTimeout,
        @DefaultValue("30s") Duration placingLease,
        @DefaultValue("9") int deliveryMinutes,
        @DefaultValue("411001") int firstPincode,
        @DefaultValue("411062") int lastPincode,
        @DefaultValue("true") boolean secureCookie) {}
