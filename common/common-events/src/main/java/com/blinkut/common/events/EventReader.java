package com.blinkut.common.events;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Turns a broker message into typed objects. Text is converted to enums here and nowhere else. */
public class EventReader {
    private record Raw(UUID eventId, String type, int schemaVersion, Instant occurredAt,
            String correlationId, String aggregateId, JsonNode payload) {}

    private final JsonMapper json;

    public EventReader(JsonMapper json) {
        this.json = json;
    }

    public <E extends Enum<E> & EventType, T> EventEnvelope<E, T> read(
            String message, Class<E> types, Class<T> payloadClass) {
        try {
            Raw raw = json.readValue(message, Raw.class);
            return new EventEnvelope<>(raw.eventId(), Enum.valueOf(types, raw.type()), raw.schemaVersion(),
                    raw.occurredAt(), raw.correlationId(), raw.aggregateId(),
                    json.treeToValue(raw.payload(), payloadClass));
        } catch (JacksonException | IllegalArgumentException | NullPointerException e) {
            throw new InvalidEventException(e);
        }
    }
}
