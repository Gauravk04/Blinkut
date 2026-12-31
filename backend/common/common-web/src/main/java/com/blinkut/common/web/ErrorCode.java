package com.blinkut.common.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** Every error an API can return. Clients and code use these values, never message text. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "The request is not valid"),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "A valid token is required"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Not allowed"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Not found"),
    SOLD_OUT(HttpStatus.CONFLICT, "Not enough stock"),
    INVALID_STATE(HttpStatus.CONFLICT, "Not possible in the current state"),
    IDEMPOTENCY_MISMATCH(HttpStatus.UNPROCESSABLE_CONTENT, "Idempotency key was used with a different request"),
    OVERLOADED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests, retry later"),
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "A dependency is unavailable, retry later"),
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }

    static ErrorCode forStatus(HttpStatusCode code) {
        for (ErrorCode error : values()) {
            if (error.status.value() == code.value()) {
                return error;
            }
        }
        return code.is4xxClientError() ? VALIDATION_FAILED : INTERNAL;
    }
}
