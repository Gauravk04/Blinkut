package com.blinkut.common.events;

import com.blinkut.common.web.CorrelationId;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores an event in the outbox table, in the same transaction as the change it describes.
 * {@link OutboxRelay} sends it to the broker afterwards, so there are no dual writes.
 */
public class OutboxPublisher {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    public OutboxPublisher(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY) // fails if the caller has no transaction
    public <E extends EventType, T> void publish(Topic topic, String key, String aggregateId, E type, T payload) {
        var event = new EventEnvelope<>(UUID.randomUUID(), type, type.schemaVersion(), Instant.now(),
                CorrelationId.current(), aggregateId, payload);
        jdbc.sql("""
                        INSERT INTO outbox (event_id, topic, msg_key, body)
                        VALUES (:eventId, :topic, :key, CAST(:body AS jsonb))""")
                .param("eventId", event.eventId())
                .param("topic", topic.topicName())
                .param("key", key)
                .param("body", json.writeValueAsString(event))
                .update();
    }
}
