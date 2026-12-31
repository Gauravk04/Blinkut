package com.blinkut.common.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.blinkut.common.test.PostgresTestConfiguration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
        "blinkut.outbox.relay.enabled=false",
        // The application scans this package, which holds the dead-letter controller.
        "blinkut.events.dead-letter-topics=ORDER_EVENTS",
        "spring.kafka.admin.auto-create=false",
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long"})
@Import(PostgresTestConfiguration.class)
class OutboxRelayTest {
    @SpringBootApplication
    static class App {}

    enum TestEventType implements EventType { NOTED }

    @Autowired OutboxPublisher publisher;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcClient jdbc;

    @Test
    void oneRunSendsABoundedShareOfABacklog() {
        new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
            for (int i = 0; i < 5; i++) {
                publisher.publish(Topic.ORDER_EVENTS, "key", UUID.randomUUID().toString(), TestEventType.NOTED, i);
            }
        });
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        var relay = new OutboxRelay(jdbc, kafka, transactionManager, 2, 2);

        relay.publishPending();
        assertThat(pending()).isEqualTo(1);

        relay.publishPending();
        assertThat(pending()).isZero();
    }

    private int pending() {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE published_at IS NULL").query(Integer.class).single();
    }
}
