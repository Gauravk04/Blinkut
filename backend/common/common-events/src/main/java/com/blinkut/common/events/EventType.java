package com.blinkut.common.events;

/** Implemented by each service's event enum. */
public interface EventType {
    String name();

    default int schemaVersion() {
        return 1;
    }
}
