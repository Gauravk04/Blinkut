package com.blinkut.common.web;

import java.time.Duration;
import java.util.Map;

/** Thrown by services; turned into the standard error response. */
public class ApiException extends RuntimeException {
    private final ErrorCode code;
    private final Duration retryAfter;
    private final transient Map<String, String> headers;

    public ApiException(ErrorCode code) {
        this(code, (Duration) null);
    }

    public ApiException(ErrorCode code, Duration retryAfter) {
        this(code, retryAfter, Map.of());
    }

    /** For errors that tell the client more, such as its place in a queue. */
    public ApiException(ErrorCode code, Duration retryAfter, Map<String, String> headers) {
        // No stack trace: "sold out" is a normal, very frequent outcome during a sale.
        super(code.message(), null, false, false);
        this.code = code;
        this.retryAfter = retryAfter;
        this.headers = Map.copyOf(headers);
    }

    /** For errors whose message names what went wrong, to be shown to the person as it is. */
    public ApiException(ErrorCode code, String message) {
        super(message, null, false, false);
        this.code = code;
        this.retryAfter = null;
        this.headers = Map.of();
    }

    public Map<String, String> headers() {
        return headers;
    }

    public ErrorCode code() {
        return code;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
