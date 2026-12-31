package com.blinkut.catalog;

import com.blinkut.common.events.EventConsumer;
import com.blinkut.common.events.EventEnvelope;
import com.blinkut.common.events.EventReader;
import com.blinkut.common.events.Topic;
import com.blinkut.contracts.order.OrderChanged;
import com.blinkut.contracts.order.OrderEventType;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Counts confirmed orders, the basis of restock suggestions. */
@Component
public class SalesProjection extends EventConsumer<OrderEventType, OrderChanged> {
    private final SalesLog sales;

    SalesProjection(EventReader reader, SalesLog sales) {
        super(reader, OrderEventType.class, OrderChanged.class);
        this.sales = sales;
    }

    @KafkaListener(topics = Topic.Names.ORDER_EVENTS, groupId = "catalog-sales")
    void on(String message) {
        consume(message);
    }

    @Override
    protected void process(EventEnvelope<OrderEventType, OrderChanged> event) {
        OrderChanged order = event.payload();
        if (event.type() == OrderEventType.ORDER_CONFIRMED) {
            sales.record(order.storeId(), order.productId(), order.orderId(), order.qty(), event.occurredAt());
        }
    }
}
