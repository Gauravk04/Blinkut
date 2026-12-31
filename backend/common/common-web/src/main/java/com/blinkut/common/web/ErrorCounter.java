package com.blinkut.common.web;

import io.micrometer.core.instrument.MeterRegistry;

/** Counts refused and failed requests by error code, so a spike can be explained. */
public class ErrorCounter {
    static final String METRIC = "blinkut.api.errors";

    private final MeterRegistry meters;

    public ErrorCounter(MeterRegistry meters) {
        this.meters = meters;
        // Registered at zero, so the first burst of a code still shows as an increase.
        for (ErrorCode code : ErrorCode.values()) {
            meters.counter(METRIC, "code", code.name());
        }
    }

    public void count(ErrorCode code) {
        meters.counter(METRIC, "code", code.name()).increment();
    }
}
