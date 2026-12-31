package com.blinkut.inventory.domain;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Watches the oversell guarantee on live data. A stock row is wrong if it holds more than it has,
 * or if its held count differs from its live reservations. The expected value is always zero.
 */
@Component
public class StockMetrics implements MeterBinder {
    public static final String MISMATCHED = "blinkut.stock.mismatched";

    private final JdbcClient jdbc;

    StockMetrics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo(MeterRegistry meters) {
        Gauge.builder(MISMATCHED, this::countMismatched).register(meters);
    }

    private double countMismatched() {
        return jdbc.sql("""
                        SELECT count(*) FROM stock s
                         WHERE s.reserved > s.on_hand
                            OR s.reserved <> (SELECT coalesce(sum(r.qty), 0) FROM reservation r
                                               WHERE r.store_id = s.store_id AND r.product_id = s.product_id
                                                 AND r.status = :held)""")
                .param("held", ReservationStatus.HELD.name())
                .query(Double.class)
                .single();
    }
}
