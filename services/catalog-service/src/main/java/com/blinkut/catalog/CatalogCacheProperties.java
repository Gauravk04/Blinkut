package com.blinkut.catalog;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * A response is refreshed after ttl. If Redis cannot be read, the old one is served for up to
 * staleLimit.
 */
@ConfigurationProperties("blinkut.catalog.cache")
public record CatalogCacheProperties(
        @DefaultValue("1s") Duration ttl,
        @DefaultValue("5m") Duration staleLimit,
        @DefaultValue("10000") long maxStores) {}
