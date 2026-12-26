package com.blinkut.checkout.domain;

import static com.blinkut.contracts.order.OrderStatus.CANCELLED;
import static com.blinkut.contracts.order.OrderStatus.CANCELLING;
import static com.blinkut.contracts.order.OrderStatus.CONFIRMED;
import static com.blinkut.contracts.order.OrderStatus.CONFIRMING;
import static com.blinkut.contracts.order.OrderStatus.PENDING_PAYMENT;
import static com.blinkut.contracts.order.OrderStatus.REFUNDED;
import static com.blinkut.contracts.order.OrderStatus.REFUNDING;

import com.blinkut.checkout.client.InventoryClient;
import com.blinkut.checkout.client.PaymentProvider;
import com.blinkut.common.web.CorrelationId;
import com.blinkut.contracts.payment.PaymentState;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Drives each unfinished order to an end state. The state is in the database, so a restart loses
 * nothing: unfinished orders are picked up again. Remote calls are safe to repeat, and state
 * changes are guarded, so two workers cannot apply a step twice.
 */
@Component
public class CheckoutSaga {
    private static final Logger log = LoggerFactory.getLogger(CheckoutSaga.class);

    private final OrderRepository orders;
    private final OrderService orderService;
    private final InventoryClient inventory;
    private final PaymentProvider payments;
    private final CheckoutProperties properties;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    CheckoutSaga(OrderRepository orders, OrderService orderService, InventoryClient inventory,
            PaymentProvider payments, CheckoutProperties properties) {
        this.orders = orders;
        this.orderService = orderService;
        this.inventory = inventory;
        this.payments = payments;
        this.properties = properties;
    }

    /** Starts work on an order now, without waiting for the next scheduled run. */
    public void trigger(UUID orderId) {
        executor.execute(() -> {
            if (orders.claim(orderId, properties.retryDelay())) {
                advance(orderId);
            }
        });
    }

    @Scheduled(fixedDelayString = "${blinkut.checkout.worker-interval:500ms}")
    void advanceDue() {
        var due = orders.claimDue(properties.batchSize(), properties.retryDelay());
        var running = due.stream().map(id -> executor.submit(() -> advance(id))).toList();
        for (var task : running) {
            try {
                task.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException e) {
                log.error("Saga step crashed", e);
            }
        }
    }

    private void advance(UUID id) {
        Order order = orders.find(id).orElseThrow();
        CorrelationId.runWith(order.correlationId(), () -> {
            try {
                Order current = order;
                while (step(current)) {
                    current = orders.find(id).orElseThrow();
                }
            } catch (RuntimeException e) {
                log.warn("Order {} will be retried", id, e);
            }
        });
    }

    /** True when the order moved and another step may follow. */
    private boolean step(Order order) {
        return switch (order.status()) {
            case PENDING_PAYMENT -> awaitPayment(order);
            case CONFIRMING -> inventory.confirm(order.reservationId())
                    ? orderService.move(order.id(), CONFIRMING, CONFIRMED)
                    : orderService.move(order.id(), CONFIRMING, REFUNDING); // sold to someone else
            case CANCELLING -> {
                inventory.release(order.reservationId());
                // Voids a pending payment, so it cannot succeed unnoticed after we gave up.
                if (order.paymentRequested()) {
                    payments.refund(order.id());
                }
                yield orderService.move(order.id(), CANCELLING, CANCELLED);
            }
            case REFUNDING -> {
                inventory.release(order.reservationId());
                payments.refund(order.id());
                yield orderService.move(order.id(), REFUNDING, REFUNDED);
            }
            case CONFIRMED, CANCELLED, REFUNDED -> false;
        };
    }

    private boolean awaitPayment(Order order) {
        if (Instant.now().isBefore(order.paymentDeadline())) {
            if (!order.paymentRequested()) {
                payments.charge(order.id(), order.amount());
                orders.markPaymentRequested(order.id());
            }
            return false;
        }
        // Timed out. Ask the provider first: the payment may have worked and the webhook got lost.
        boolean paid = order.paymentRequested() && payments.state(order.id()) == PaymentState.SUCCEEDED;
        return orderService.move(order.id(), PENDING_PAYMENT, paid ? CONFIRMING : CANCELLING);
    }

    @PreDestroy
    void stop() {
        executor.close();
    }
}
