package com.blinkut.common.events;

/** The message cannot be understood. Retrying will not help, so it goes straight to the DLQ. */
public class InvalidEventException extends RuntimeException {
    public InvalidEventException(Throwable cause) {
        super(cause);
    }
}
