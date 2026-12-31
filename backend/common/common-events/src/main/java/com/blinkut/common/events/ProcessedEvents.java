package com.blinkut.common.events;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Remembers handled events, in the same transaction as the work they caused. */
public class ProcessedEvents {
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    public ProcessedEvents(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Runs the work unless this consumer already did it. A failure undoes both. */
    public void runOnce(String consumer, UUID eventId, Runnable work) {
        transaction.executeWithoutResult(status -> {
            int added = jdbc.sql("""
                            INSERT INTO processed_event (consumer, event_id) VALUES (:consumer, :eventId)
                            ON CONFLICT DO NOTHING""")
                    .param("consumer", consumer)
                    .param("eventId", eventId)
                    .update();
            if (added == 1) {
                work.run();
            }
        });
    }
}
