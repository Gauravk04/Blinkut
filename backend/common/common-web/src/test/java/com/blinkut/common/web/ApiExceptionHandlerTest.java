package com.blinkut.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class ApiExceptionHandlerTest {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final ApiExceptionHandler handler = new ApiExceptionHandler(new ErrorCounter(meters));

    @Test
    void countsRefusalsAndUnexpectedFailuresByCode() {
        handler.handleApi(new ApiException(ErrorCode.SOLD_OUT));
        handler.handleApi(new ApiException(ErrorCode.SOLD_OUT));
        handler.handleUnexpected(new IllegalStateException("boom"));

        assertThat(count(ErrorCode.SOLD_OUT)).isEqualTo(2);
        assertThat(count(ErrorCode.INTERNAL)).isEqualTo(1);
    }

    private double count(ErrorCode code) {
        return meters.get(ErrorCounter.METRIC).tag("code", code.name()).counter().count();
    }
}
