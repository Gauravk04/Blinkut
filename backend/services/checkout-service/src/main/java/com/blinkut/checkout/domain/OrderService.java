package com.blinkut.checkout.domain;

import com.blinkut.common.data.StateTransitions;
import com.blinkut.common.events.OutboxPublisher;
import com.blinkut.common.events.Topic;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.CorrelationId;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.contracts.order.OrderChanged;
import com.blinkut.contracts.order.OrderEventType;
import com.blinkut.contracts.order.OrderStatus;
import com.blinkut.contracts.payment.PaymentEventType;
import com.blinkut.contracts.payment.PaymentWebhook;
import java.util.Objects;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every change to an order. Each method is one transaction, including its events. */
@Service
public class OrderService {
    private final OrderRepository orders;
    private final StateTransitions transitions;
    private final OutboxPublisher outbox;
    private final CheckoutProperties properties;
    private final ApplicationEventPublisher events;
    private final PriceRepository prices;

    OrderService(OrderRepository orders, StateTransitions transitions, OutboxPublisher outbox,
            CheckoutProperties properties, ApplicationEventPublisher events, PriceRepository prices) {
        this.prices = prices;
        this.events = events;
        this.orders = orders;
        this.transitions = transitions;
        this.outbox = outbox;
        this.properties = properties;
    }

    /** Returns the order for the reservation, creating it only if there is none. */
    @Transactional
    public Order create(UUID reservationId, String userId, String storeId, String productId, int qty) {
        long unitPrice = prices.find(productId).orElse(properties.unitPrice());
        var created = orders.insert(UUID.randomUUID(), reservationId, userId, storeId, productId, qty,
                unitPrice * qty, properties.paymentTimeout(), CorrelationId.current());
        created.ifPresent(order -> {
            publish(OrderEventType.ORDER_CREATED, order, order.status());
            events.publishEvent(new OrderMoved(order.id(), null, order.status()));
        });
        return created.orElseGet(() -> orders.findByReservation(reservationId).orElseThrow());
    }

    /** False when the order was no longer in the expected state. */
    @Transactional
    public boolean move(UUID id, OrderStatus from, OrderStatus to) {
        if (!transitions.move(OrderTable.ORDERS, id, from, to)) {
            return false;
        }
        orders.dueNow(id);
        events.publishEvent(new OrderMoved(id, from, to));
        Order order = orders.find(id).orElseThrow();
        switch (to) {
            case CONFIRMED -> publish(OrderEventType.ORDER_CONFIRMED, order, to);
            case CANCELLED -> publish(OrderEventType.ORDER_CANCELLED, order, to);
            case REFUNDED -> publish(OrderEventType.ORDER_REFUNDED, order, to);
            case PENDING_PAYMENT, CONFIRMING, CANCELLING, REFUNDING -> { }
        }
        return true;
    }

    /** Applies a verified payment result. Late and repeated results are safe. */
    @Transactional
    public void applyPayment(PaymentWebhook payment) {
        Order order = orders.lock(payment.orderId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (payment.amount() != null && !Objects.equals(payment.amount(), order.amount())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        PaymentEventType event = switch (payment.type()) {
            case PAYMENT_SUCCEEDED -> {
                switch (order.status()) {
                    case PENDING_PAYMENT -> move(order.id(), order.status(), OrderStatus.CONFIRMING);
                    // We gave up on the order but the money was taken: give it back.
                    case CANCELLING, CANCELLED -> move(order.id(), order.status(), OrderStatus.REFUNDING);
                    case CONFIRMING, CONFIRMED, REFUNDING, REFUNDED -> { }
                }
                yield PaymentEventType.PAYMENT_SUCCEEDED;
            }
            case PAYMENT_FAILED -> {
                if (order.status() == OrderStatus.PENDING_PAYMENT) {
                    move(order.id(), order.status(), OrderStatus.CANCELLING);
                }
                yield PaymentEventType.PAYMENT_FAILED;
            }
        };
        outbox.publish(Topic.PAYMENT_EVENTS, order.id().toString(), order.id().toString(), event, payment);
    }

    private void publish(OrderEventType type, Order o, OrderStatus status) {
        outbox.publish(Topic.ORDER_EVENTS, o.id().toString(), o.id().toString(), type,
                new OrderChanged(o.id(), o.reservationId(), o.userId(), o.storeId(), o.productId(),
                        o.qty(), o.amount(), status));
    }
}
