package com.blinkut.tools;

import java.time.Duration;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Assertions that always run (unlike {@code assert}), and waiting. */
public final class Checks {
    private static final Duration WAIT_STEP = Duration.ofSeconds(1);

    private Checks() {}

    static void require(boolean condition, Supplier<String> failure) {
        if (!condition) {
            throw new AssertionError(failure.get());
        }
    }

    /** Waits until the condition holds, looking once a second. */
    static void waitFor(Duration limit, BooleanSupplier condition, String failure) {
        long deadline = System.nanoTime() + limit.toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            sleep(WAIT_STEP);
        }
        throw new AssertionError(failure);
    }

    static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }

    /** Seconds since a {@link System#nanoTime()} reading, to one decimal. */
    static String secondsSince(long startedNanos) {
        return String.format(Locale.ROOT, "%.1fs", (System.nanoTime() - startedNanos) / 1e9);
    }
}
