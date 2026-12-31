package com.blinkut.common.events;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.jdbc.core.simple.JdbcClient;

/** How far the outbox relay is behind: rows waiting, and the age of the oldest one. */
public class OutboxMetrics implements MeterBinder {
    static final String PENDING = "blinkut.outbox.pending";
    static final String OLDEST_AGE = "blinkut.outbox.oldest.age";

    private final JdbcClient jdbc;

    public OutboxMetrics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo(MeterRegistry meters) {
        Gauge.builder(PENDING, () -> query("SELECT count(*) FROM outbox WHERE published_at IS NULL"))
                .register(meters);
        Gauge.builder(OLDEST_AGE, () -> query("""
                        SELECT coalesce(extract(epoch FROM now() - min(created_at)), 0)
                          FROM outbox WHERE published_at IS NULL"""))
                .baseUnit("seconds")
                .register(meters);
    }

    private double query(String sql) {
        return jdbc.sql(sql).query(Double.class).single();
    }
}
