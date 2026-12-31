package com.blinkut.common.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private final ErrorCounter errors;

    ApiExceptionHandler(ErrorCounter errors) {
        this.errors = errors;
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> handleApi(ApiException ex) {
        errors.count(ex.code());
        var response = ResponseEntity.status(ex.code().status());
        if (ex.retryAfter() != null) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, ex.retryAfter().toSeconds())));
        }
        ex.headers().forEach(response::header);
        return response.body(new ErrorResponse(ex.code(), ex.getMessage(), CorrelationId.current()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unhandled error", ex);
        errors.count(ErrorCode.INTERNAL);
        return ResponseEntity.internalServerError().body(ErrorResponse.of(ErrorCode.INTERNAL));
    }

    /** Framework errors (bad JSON, validation, unknown path) get the same body. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ErrorCode code = ErrorCode.forStatus(status);
        errors.count(code);
        return ResponseEntity.status(status)
                .headers(headers)
                .body(ErrorResponse.of(code));
    }
}
