package com.blinkut.checkout.domain;

import com.blinkut.contracts.order.OrderStatus;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Logs and counts saga steps once they are committed. */
@Component
class OrderObserver {
    static final String METRIC = "blinkut.orders";
    private static final Logger log = LoggerFactory.getLogger(OrderObserver.class);

    private final MeterRegistry meters;

    OrderObserver(MeterRegistry meters) {
        this.meters = meters;
        // Registered at zero, so the first order to reach a state still shows as an increase.
        for (OrderStatus status : OrderStatus.values()) {
            meters.counter(METRIC, "status", status.name());
        }
    }

    @TransactionalEventListener
    void onOrderMoved(OrderMoved move) {
        meters.counter(METRIC, "status", move.to().name()).increment();
        log.atInfo()
                .addKeyValue("order_id", move.orderId())
                .addKeyValue("from", move.from())
                .addKeyValue("to", move.to())
                .log("Order moved");
    }
}
