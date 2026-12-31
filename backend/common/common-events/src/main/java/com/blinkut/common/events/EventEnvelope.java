package com.blinkut.common.events;

import java.time.Instant;
import java.util.UUID;

public record EventEnvelope<E extends EventType, T>(
        UUID eventId,
        E type,
        int schemaVersion,
        Instant occurredAt,
        String correlationId,
        String aggregateId,
        T payload) {}
