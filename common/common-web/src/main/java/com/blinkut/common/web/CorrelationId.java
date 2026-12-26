package com.blinkut.common.web;

import java.util.UUID;
import org.slf4j.MDC;

/** The ID that ties together all logs and events of one user request. */
public final class CorrelationId {
    public static final String HEADER = "X-Correlation-Id";
    public static final String LOG_KEY = "correlation_id";

    private CorrelationId() {}

    /** The current ID, or a new one when there is none (for example in a scheduled job). */
    public static String current() {
        String id = MDC.get(LOG_KEY);
        return id != null ? id : UUID.randomUUID().toString();
    }

    /** Runs background work under the ID of the request that caused it. */
    public static void runWith(String id, Runnable work) {
        String previous = MDC.get(LOG_KEY);
        MDC.put(LOG_KEY, id);
        try {
            work.run();
        } finally {
            if (previous == null) {
                MDC.remove(LOG_KEY);
            } else {
                MDC.put(LOG_KEY, previous);
            }
        }
    }

    /** Keeps a caller's ID only if it is a UUID, so arbitrary text never reaches the logs. */
    static String accept(String candidate) {
        if (candidate != null) {
            try {
                return UUID.fromString(candidate).toString();
            } catch (IllegalArgumentException ignored) {
                // fall through to a new ID
            }
        }
        return UUID.randomUUID().toString();
    }
}
