package com.blinkut.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.events.EventEnvelope;
import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.contracts.order.OrderChanged;
import com.blinkut.contracts.order.OrderEventType;
import com.blinkut.contracts.order.OrderStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Broker delivery is covered by common-events; here the handler is called directly. */
@SpringBootTest(properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false"})
@Import(PostgresTestConfiguration.class)
class OrderNotifierTest {
    @Autowired OrderNotifier notifier;
    @Autowired JsonMapper json;
    @Autowired JdbcClient jdbc;

    @Test
    void notifiesOnceEvenWhenRedelivered() {
        UUID order = UUID.randomUUID();
        String message = event(OrderEventType.ORDER_CONFIRMED, order, OrderStatus.CONFIRMED);

        notifier.consume(message);
        notifier.consume(message);

        assertThat(notifications(order)).isEqualTo(1);
    }

    @Test
    void saysNothingWhenTheOrderIsOnlyCreated() {
        UUID order = UUID.randomUUID();

        notifier.consume(event(OrderEventType.ORDER_CREATED, order, OrderStatus.PENDING_PAYMENT));

        assertThat(notifications(order)).isZero();
    }

    private String event(OrderEventType type, UUID order, OrderStatus status) {
        var payload = new OrderChanged(order, UUID.randomUUID(), "u1", "s1", "p1", 1, 10_000, status);
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(),
                UUID.randomUUID().toString(), order.toString(), payload));
    }

    private int notifications(UUID order) {
        return jdbc.sql("SELECT count(*) FROM notification WHERE order_id = :id")
                .param("id", order).query(Integer.class).single();
    }
}
