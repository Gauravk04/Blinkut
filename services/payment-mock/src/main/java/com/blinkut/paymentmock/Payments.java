package com.blinkut.paymentmock;

import com.blinkut.common.web.CorrelationId;
import com.blinkut.common.web.HmacSigner;
import com.blinkut.common.web.ServiceClients;
import com.blinkut.contracts.payment.PaymentOutcome;
import com.blinkut.contracts.payment.PaymentState;
import com.blinkut.contracts.payment.PaymentWebhook;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

/** An in-memory payment provider that is deliberately unreliable. */
@Component
class Payments {
    private static final Logger log = LoggerFactory.getLogger(Payments.class);

    private final ConcurrentHashMap<UUID, PaymentState> states = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4);
    private final MockProperties properties;
    private final JsonMapper json;
    private final RestClient http;
    private final HmacSigner signer;

    Payments(MockProperties properties, JsonMapper json, ServiceClients clients) {
        this.properties = properties;
        this.json = json;
        this.http = clients.create(properties.webhookUrl(), Duration.ofSeconds(5));
        this.signer = new HmacSigner(properties.webhookSecret(), Duration.ofMinutes(5), Clock.systemUTC());
    }

    /** Charging the same order again does nothing. */
    PaymentState charge(UUID orderId, long amount) {
        if (states.putIfAbsent(orderId, PaymentState.PENDING) == null) {
            String correlationId = CorrelationId.current();
            later(() -> settle(orderId, amount, correlationId), delay());
        }
        return state(orderId);
    }

    PaymentState state(UUID orderId) {
        return states.getOrDefault(orderId, PaymentState.UNKNOWN);
    }

    void refund(UUID orderId) {
        states.put(orderId, PaymentState.REFUNDED);
        log.info("Refunded order {}", orderId);
    }

    private void settle(UUID orderId, long amount, String correlationId) {
        boolean failed = chance(properties.failureRate());
        PaymentState result = failed ? PaymentState.FAILED : PaymentState.SUCCEEDED;
        if (!states.replace(orderId, PaymentState.PENDING, result)) {
            return; // voided while pending
        }
        if (chance(properties.lostWebhookRate())) {
            log.info("Losing the webhook for order {} on purpose", orderId);
            return;
        }
        var webhook = new PaymentWebhook(UUID.randomUUID().toString(),
                failed ? PaymentOutcome.PAYMENT_FAILED : PaymentOutcome.PAYMENT_SUCCEEDED, orderId, amount);
        byte[] body = json.writeValueAsBytes(webhook);
        deliver(body, correlationId, 1);
        if (chance(properties.duplicateRate())) {
            later(() -> deliver(body, correlationId, 1), delay());
        }
    }

    private void deliver(byte[] body, String correlationId, int attempt) {
        CorrelationId.runWith(correlationId, () -> {
            try {
                http.post()
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Signature", signer.sign(body, Instant.now()))
                        .body(body)
                        .retrieve()
                        .toBodilessEntity();
            } catch (RestClientException e) {
                log.warn("Webhook delivery {} of {} failed", attempt, properties.deliveryAttempts(), e);
                if (attempt < properties.deliveryAttempts()) {
                    later(() -> deliver(body, correlationId, attempt + 1), Duration.ofSeconds(attempt));
                }
            }
        });
    }

    private Duration delay() {
        long min = properties.minDelay().toMillis();
        long max = Math.max(min, properties.maxDelay().toMillis());
        return Duration.ofMillis(ThreadLocalRandom.current().nextLong(min, max + 1));
    }

    private static boolean chance(double rate) {
        return ThreadLocalRandom.current().nextDouble() < rate;
    }

    private void later(Runnable task, Duration delay) {
        scheduler.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdown();
    }
}
