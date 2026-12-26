package com.blinkut.common.events;

/** A consumer whose {@link #handle} runs once per event, even if the broker delivers it again. */
public abstract class IdempotentConsumer<E extends Enum<E> & EventType, T> extends EventConsumer<E, T> {
    private final ProcessedEvents processed;
    private final String consumerName;

    protected IdempotentConsumer(EventReader reader, ProcessedEvents processed, String consumerName,
            Class<E> types, Class<T> payloadClass) {
        super(reader, types, payloadClass);
        this.processed = processed;
        this.consumerName = consumerName;
    }

    @Override
    protected final void process(EventEnvelope<E, T> event) {
        processed.runOnce(consumerName, event.eventId(), () -> handle(event));
    }

    protected abstract void handle(EventEnvelope<E, T> event);
}
