package com.blinkut.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.checkout.client.InventoryClient;
import com.blinkut.checkout.client.PaymentProvider;
import com.blinkut.common.test.Concurrently;
import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.HmacSigner;
import com.blinkut.common.web.TokenService;
import com.blinkut.contracts.order.OrderStatus;
import com.blinkut.contracts.payment.PaymentOutcome;
import com.blinkut.contracts.payment.PaymentState;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The saga over real HTTP and Postgres, with a controllable inventory and payment provider. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({PostgresTestConfiguration.class, CheckoutFlowTest.Fakes.class})
class CheckoutFlowTest {
    static class FakeInventory implements InventoryClient {
        final Set<UUID> confirmed = ConcurrentHashMap.newKeySet();
        final Set<UUID> released = ConcurrentHashMap.newKeySet();
        final AtomicBoolean soldOutOnConfirm = new AtomicBoolean();
        final AtomicBoolean down = new AtomicBoolean();

        @Override
        public Hold hold(UUID id, String userId, Duration atLeast) {
            return new Hold("s1", "p1", 2);
        }

        @Override
        public boolean confirm(UUID id) {
            if (down.get()) {
                throw new ApiException(ErrorCode.UNAVAILABLE);
            }
            if (soldOutOnConfirm.get()) {
                return false;
            }
            confirmed.add(id);
            return true;
        }

        @Override
        public void release(UUID id) {
            released.add(id);
        }
    }

    static class FakePayments implements PaymentProvider {
        final Map<UUID, PaymentState> states = new ConcurrentHashMap<>();

        @Override
        public void charge(UUID orderId, long amount) {
            states.putIfAbsent(orderId, PaymentState.PENDING);
        }

        @Override
        public PaymentState state(UUID orderId) {
            return states.getOrDefault(orderId, PaymentState.UNKNOWN);
        }

        @Override
        public void refund(UUID orderId) {
            states.put(orderId, PaymentState.REFUNDED);
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        FakeInventory fakeInventory() {
            return new FakeInventory();
        }

        @Bean
        @Primary
        FakePayments fakePayments() {
            return new FakePayments();
        }
    }

    @LocalServerPort int port;
    @Autowired JsonMapper json;
    @Autowired TokenService tokens;
    @Autowired FakeInventory inventory;
    @Autowired FakePayments payments;
    @Autowired JdbcClient jdbc;
    @Autowired MeterRegistry meters;

    private final HttpClient http = HttpClient.newHttpClient();
    private final HmacSigner signer = new HmacSigner("whsec_test", Duration.ofMinutes(5), Clock.systemUTC());
    private String user;

    @BeforeEach
    void reset() {
        inventory.soldOutOnConfirm.set(false);
        inventory.down.set(false);
        user = tokens.issue("u-" + UUID.randomUUID());
    }

    @Test
    void successfulPaymentConfirmsTheOrder() throws Exception {
        UUID reservation = UUID.randomUUID();
        UUID order = checkout(reservation);
        awaitCharge(order);

        assertThat(webhook(order, PaymentOutcome.PAYMENT_SUCCEEDED).statusCode()).isEqualTo(200);

        await(order, OrderStatus.CONFIRMED);
        assertThat(inventory.confirmed).contains(reservation);
        assertThat(eventCount(order, "order.events")).isEqualTo(2); // created and confirmed
        assertThat(meters.get("blinkut.orders").tag("status", OrderStatus.CONFIRMED.name()).counter().count())
                .isPositive();
    }

    @Test
    void failedPaymentReleasesTheStock() throws Exception {
        UUID reservation = UUID.randomUUID();
        UUID order = checkout(reservation);

        webhook(order, PaymentOutcome.PAYMENT_FAILED);

        await(order, OrderStatus.CANCELLED);
        assertThat(inventory.released).contains(reservation);
    }

    @Test
    void timeoutCancelsAndALatePaymentIsRefunded() throws Exception {
        UUID order = checkout(UUID.randomUUID());
        await(order, OrderStatus.CANCELLED);
        assertThat(payments.state(order)).isEqualTo(PaymentState.REFUNDED); // the pending charge is voided

        webhook(order, PaymentOutcome.PAYMENT_SUCCEEDED);

        await(order, OrderStatus.REFUNDED);
        assertThat(payments.state(order)).isEqualTo(PaymentState.REFUNDED);
    }

    @Test
    void lostWebhookIsRecoveredByAskingTheProvider() throws Exception {
        UUID order = checkout(UUID.randomUUID());
        awaitCharge(order);
        payments.states.put(order, PaymentState.SUCCEEDED);

        await(order, OrderStatus.CONFIRMED);
    }

    @Test
    void paidButNoStockLeftIsRefunded() throws Exception {
        inventory.soldOutOnConfirm.set(true);
        UUID order = checkout(UUID.randomUUID());

        webhook(order, PaymentOutcome.PAYMENT_SUCCEEDED);

        await(order, OrderStatus.REFUNDED);
    }

    @Test
    void confirmationIsRetriedWhileInventoryIsDown() throws Exception {
        inventory.down.set(true);
        UUID order = checkout(UUID.randomUUID());
        webhook(order, PaymentOutcome.PAYMENT_SUCCEEDED);
        Thread.sleep(500);
        assertThat(status(order)).isEqualTo(OrderStatus.CONFIRMING);

        inventory.down.set(false);

        await(order, OrderStatus.CONFIRMED);
    }

    @Test
    void repeatedCheckoutsCreateOneOrder() {
        UUID reservation = UUID.randomUUID();

        var sameKey = Concurrently.run(10, i -> () -> checkout(reservation, "key-1"));
        UUID otherKey = checkout(reservation, "key-2");

        assertThat(sameKey).containsOnly(otherKey);
    }

    @Test
    void sameKeyForAnotherReservationIsRejected() throws Exception {
        String key = UUID.randomUUID().toString();
        checkout(UUID.randomUUID(), key);

        assertThat(postCheckout(UUID.randomUUID(), key).statusCode()).isEqualTo(422);
    }

    @Test
    void repeatedWebhookIsAppliedOnce() throws Exception {
        UUID order = checkout(UUID.randomUUID());
        byte[] body = body("evt-" + order, order, PaymentOutcome.PAYMENT_SUCCEEDED);

        var responses = Concurrently.run(5, i -> () -> send(body, signer.sign(body, Instant.now())));

        assertThat(responses).allSatisfy(r -> assertThat(r.statusCode()).isEqualTo(200));
        await(order, OrderStatus.CONFIRMED);
        assertThat(eventCount(order, "payment.events")).isEqualTo(1);
    }

    @Test
    void unsignedOrWronglySignedWebhookIsRejected() throws Exception {
        UUID order = checkout(UUID.randomUUID());
        byte[] body = body("evt-x" + order, order, PaymentOutcome.PAYMENT_SUCCEEDED);
        var wrongKey = new HmacSigner("other", Duration.ofMinutes(5), Clock.systemUTC());

        assertThat(send(body, null).statusCode()).isEqualTo(401);
        assertThat(send(body, wrongKey.sign(body, Instant.now())).statusCode()).isEqualTo(401);
        assertThat(status(order)).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void anotherUsersOrderIsNotVisible() throws Exception {
        UUID order = checkout(UUID.randomUUID());
        user = tokens.issue("someone-else");

        assertThat(get(order).statusCode()).isEqualTo(404);
    }

    private UUID checkout(UUID reservation) {
        return checkout(reservation, UUID.randomUUID().toString());
    }

    private UUID checkout(UUID reservation, String key) {
        try {
            var response = postCheckout(reservation, key);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
            return UUID.fromString(json.readTree(response.body()).get("id").asString());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpResponse<String> postCheckout(UUID reservation, String key)
            throws IOException, InterruptedException {
        return http.send(request("/api/checkout")
                        .header("Authorization", "Bearer " + user)
                        .header("Idempotency-Key", key)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"reservation_id\":\"" + reservation + "\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(UUID order) throws IOException, InterruptedException {
        return http.send(request("/api/orders/" + order).header("Authorization", "Bearer " + user).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private OrderStatus status(UUID order) throws IOException, InterruptedException {
        JsonNode body = json.readTree(get(order).body());
        return OrderStatus.valueOf(body.get("status").asString());
    }

    private HttpResponse<String> webhook(UUID order, PaymentOutcome outcome)
            throws IOException, InterruptedException {
        byte[] body = body(UUID.randomUUID().toString(), order, outcome);
        return send(body, signer.sign(body, Instant.now()));
    }

    private static byte[] body(String eventId, UUID order, PaymentOutcome outcome) {
        return ("{\"event_id\":\"" + eventId + "\",\"type\":\"" + outcome + "\",\"order_id\":\"" + order
                + "\",\"amount\":20000}").getBytes(StandardCharsets.UTF_8);
    }

    private HttpResponse<String> send(byte[] body, String signature) {
        var request = request("/api/payments/webhook")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        if (signature != null) {
            request.header("X-Signature", signature);
        }
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private int eventCount(UUID order, String topic) {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE msg_key = :key AND topic = :topic")
                .param("key", order.toString()).param("topic", topic)
                .query(Integer.class).single();
    }

    private void awaitCharge(UUID order) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (payments.state(order) == PaymentState.UNKNOWN) {
            assertThat(System.nanoTime()).as("never charged").isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    private void await(UUID order, OrderStatus expected) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (status(order) != expected && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertThat(status(order)).isEqualTo(expected);
    }
}
