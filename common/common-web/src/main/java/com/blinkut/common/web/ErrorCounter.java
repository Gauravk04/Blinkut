package com.blinkut.common.web;

import io.micrometer.core.instrument.MeterRegistry;

/** Counts refused and failed requests by error code, so a spike can be explained. */
public class ErrorCounter {
    static final String METRIC = "blinkut.api.errors";

    private final MeterRegistry meters;

    public ErrorCounter(MeterRegistry meters) {
        this.meters = meters;
    }

    public void count(ErrorCode code) {
        meters.counter(METRIC, "code", code.name()).increment();
    }
}
