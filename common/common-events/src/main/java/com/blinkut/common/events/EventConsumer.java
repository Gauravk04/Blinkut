package com.blinkut.common.events;

import com.blinkut.common.web.CorrelationId;
import org.slf4j.MDC;

/**
 * Base for every consumer: reads the event and restores its correlation ID for logging.
 * Use this directly only when handling an event twice is harmless; otherwise use
 * {@link IdempotentConsumer}.
 */
public abstract class EventConsumer<E extends Enum<E> & EventType, T> {
    private final EventReader reader;
    private final Class<E> types;
    private final Class<T> payloadClass;

    protected EventConsumer(EventReader reader, Class<E> types, Class<T> payloadClass) {
        this.reader = reader;
        this.types = types;
        this.payloadClass = payloadClass;
    }

    /** Call this from the subclass's @KafkaListener method. */
    public void consume(String message) {
        EventEnvelope<E, T> event = reader.read(message, types, payloadClass);
        MDC.put(CorrelationId.LOG_KEY, event.correlationId());
        try {
            process(event);
        } finally {
            MDC.remove(CorrelationId.LOG_KEY);
        }
    }

    protected abstract void process(EventEnvelope<E, T> event);
}
