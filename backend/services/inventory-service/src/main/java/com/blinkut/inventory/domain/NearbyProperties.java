package com.blinkut.inventory.domain;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** How far, and how many stores, to try when the chosen store is sold out. */
@ConfigurationProperties("blinkut.nearby")
public record NearbyProperties(
        @DefaultValue("25") double maxDistanceKm,
        @DefaultValue("3") int maxStores) {}
