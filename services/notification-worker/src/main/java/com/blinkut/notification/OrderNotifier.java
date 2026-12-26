package com.blinkut.notification;

import com.blinkut.common.events.EventEnvelope;
import com.blinkut.common.events.EventReader;
import com.blinkut.common.events.IdempotentConsumer;
import com.blinkut.common.events.ProcessedEvents;
import com.blinkut.common.events.Topic;
import com.blinkut.contracts.order.OrderChanged;
import com.blinkut.contracts.order.OrderEventType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Records one notification per finished order. Sending is mocked: the row stands for the message. */
@Component
public class OrderNotifier extends IdempotentConsumer<OrderEventType, OrderChanged> {
    private static final Logger log = LoggerFactory.getLogger(OrderNotifier.class);

    private final JdbcClient jdbc;

    OrderNotifier(EventReader reader, ProcessedEvents processed, JdbcClient jdbc) {
        super(reader, processed, "order-notifier", OrderEventType.class, OrderChanged.class);
        this.jdbc = jdbc;
    }

    @KafkaListener(topics = Topic.Names.ORDER_EVENTS, groupId = "notification-worker")
    void on(String message) {
        consume(message);
    }

    @Override
    protected void handle(EventEnvelope<OrderEventType, OrderChanged> event) {
        switch (event.type()) {
            case ORDER_CONFIRMED, ORDER_CANCELLED, ORDER_REFUNDED -> record(event.type(), event.payload());
            case ORDER_CREATED -> { } // nothing to tell yet
        }
    }

    private void record(OrderEventType type, OrderChanged order) {
        jdbc.sql("INSERT INTO notification (order_id, user_id, type) VALUES (:order, :user, :type)")
                .param("order", order.orderId())
                .param("user", order.userId())
                .param("type", type.name())
                .update();
        log.info("Notification {} for order {}", type, order.orderId());
    }
}
