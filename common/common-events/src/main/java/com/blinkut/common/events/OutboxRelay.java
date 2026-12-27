package com.blinkut.common.events;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends outbox rows to the broker, oldest first. A database lock keeps one instance active per
 * service, which preserves order. A row is marked only after the broker acknowledges it, so
 * delivery is at least once and consumers must tolerate repeats.
 */
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private record Row(long id, String topic, String key, String body) {}

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transaction;
    private final int batchSize;
    private final int maxBatches;

    public OutboxRelay(JdbcClient jdbc, KafkaTemplate<String, String> kafka,
            PlatformTransactionManager transactionManager, int batchSize, int maxBatches) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.transaction = new TransactionTemplate(transactionManager);
        this.batchSize = batchSize;
        this.maxBatches = maxBatches;
    }

    /** Keeps going while there is a backlog, but ends after a while; the next run continues. */
    @Scheduled(fixedDelayString = "${blinkut.outbox.relay.interval:100ms}")
    public void publishPending() {
        int batches = 1;
        while (publishBatch() == batchSize && batches < maxBatches) {
            batches++;
        }
    }

    private int publishBatch() {
        return transaction.execute(status -> {
            boolean leader = jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtext(current_schema() || '.outbox'))")
                    .query(Boolean.class)
                    .single();
            if (!leader) {
                return 0;
            }
            List<Row> rows = jdbc.sql("""
                            SELECT id, topic, msg_key AS key, body::text AS body FROM outbox
                             WHERE published_at IS NULL ORDER BY id LIMIT :limit""")
                    .param("limit", batchSize)
                    .query(Row.class)
                    .list();
            List<Long> sent = send(rows);
            if (!sent.isEmpty()) {
                jdbc.sql("UPDATE outbox SET published_at = now() WHERE id IN (:ids)")
                        .param("ids", sent)
                        .update();
            }
            return sent.size();
        });
    }

    /** Returns the IDs acknowledged before the first failure; the rest are sent again later. */
    private List<Long> send(List<Row> rows) {
        var pending = rows.stream().map(r -> kafka.send(r.topic(), r.key(), r.body())).toList();
        var sent = new ArrayList<Long>(rows.size());
        try {
            for (int i = 0; i < pending.size(); i++) {
                pending.get(i).get(10, TimeUnit.SECONDS);
                sent.add(rows.get(i).id());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            log.warn("Broker did not accept an event, {} of {} sent", sent.size(), rows.size(), e);
        }
        return sent;
    }
}
