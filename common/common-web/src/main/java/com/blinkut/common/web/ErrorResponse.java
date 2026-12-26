package com.blinkut.common.web;

public record ErrorResponse(ErrorCode code, String message, String correlationId) {
    public static ErrorResponse of(ErrorCode code) {
        return new ErrorResponse(code, code.message(), CorrelationId.current());
    }
}
