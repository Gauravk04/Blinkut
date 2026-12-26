package com.blinkut.common.events;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("blinkut.events")
public record EventsProperties(
        @DefaultValue("12") int partitions,
        @DefaultValue("1") short replicas,
        @DefaultValue("200") int relayBatchSize,
        @DefaultValue("3") long retries,
        @DefaultValue("1000") long retryDelayMillis) {}
