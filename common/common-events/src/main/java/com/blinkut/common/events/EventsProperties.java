package com.blinkut.common.events;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Settings for topics, the outbox relay and retries. A retention of -1 keeps events for ever. */
@ConfigurationProperties("blinkut.events")
public record EventsProperties(
        @DefaultValue("12") int partitions,
        @DefaultValue("1") short replicas,
        @DefaultValue("-1") long retentionMillis,
        @DefaultValue("200") int relayBatchSize,
        @DefaultValue("3") long retries,
        @DefaultValue("1000") long retryDelayMillis,
        @DefaultValue List<Topic> deadLetterTopics) {}
