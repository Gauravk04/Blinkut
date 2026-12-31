package com.blinkut.common.data;

import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.ErrorCounter;
import com.blinkut.common.web.ErrorResponse;
import java.time.Duration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** When no database connection frees up in time, ask the client to come back rather than fail. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class DatabaseOverloadHandler {
    private static final Duration RETRY_AFTER = Duration.ofSeconds(1);

    private final ErrorCounter errors;

    DatabaseOverloadHandler(ErrorCounter errors) {
        this.errors = errors;
    }

    @ExceptionHandler({CannotCreateTransactionException.class, CannotGetJdbcConnectionException.class})
    ResponseEntity<ErrorResponse> handle() {
        errors.count(ErrorCode.OVERLOADED);
        return ResponseEntity.status(ErrorCode.OVERLOADED.status())
                .header(HttpHeaders.RETRY_AFTER, Long.toString(RETRY_AFTER.toSeconds()))
                .body(ErrorResponse.of(ErrorCode.OVERLOADED));
    }
}
