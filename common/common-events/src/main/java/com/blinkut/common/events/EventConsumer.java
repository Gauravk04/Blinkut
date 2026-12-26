package com.blinkut.common.events;

import com.blinkut.common.web.CorrelationId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base for every consumer: reads the event and restores its correlation ID for logging.
 * Use this directly only when handling an event twice is harmless; otherwise use
 * {@link IdempotentConsumer}.
 */
public abstract class EventConsumer<E extends Enum<E> & EventType, T> {
    private static final Logger log = LoggerFactory.getLogger(EventConsumer.class);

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
        CorrelationId.runWith(event.correlationId(), () -> {
            process(event);
            log.atInfo()
                    .addKeyValue("event_type", event.type())
                    .addKeyValue("aggregate_id", event.aggregateId())
                    .log("Event handled");
        });
    }

    protected abstract void process(EventEnvelope<E, T> event);
}
