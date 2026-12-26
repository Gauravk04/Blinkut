package com.blinkut.common.web;

import java.time.Duration;

/** Thrown by services; turned into the standard error response. */
public class ApiException extends RuntimeException {
    private final ErrorCode code;
    private final Duration retryAfter;

    public ApiException(ErrorCode code) {
        this(code, null);
    }

    public ApiException(ErrorCode code, Duration retryAfter) {
        // No stack trace: "sold out" is a normal, very frequent outcome during a sale.
        super(code.message(), null, false, false);
        this.code = code;
        this.retryAfter = retryAfter;
    }

    public ErrorCode code() {
        return code;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
