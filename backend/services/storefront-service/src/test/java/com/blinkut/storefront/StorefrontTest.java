package com.blinkut.storefront;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.test.Concurrently;
import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.contracts.order.OrderStatus;
import com.blinkut.storefront.client.Backend;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The website's API over real HTTP and Postgres, with stand-in inventory, checkout and catalog. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({PostgresTestConfiguration.class, StorefrontTest.Fakes.class})
class StorefrontTest {
    static class FakeBackend implements Backend {
        final Map<String, Integer> stock = new ConcurrentHashMap<>();
        final Map<UUID, String> holds = new ConcurrentHashMap<>();
        final Map<String, UUID> checkouts = new ConcurrentHashMap<>();
        final Map<String, Long> prices = new ConcurrentHashMap<>();
        final Map<UUID, OrderStatus> statuses = new ConcurrentHashMap<>();
        final List<UUID> released = new CopyOnWriteArrayList<>();
        final AtomicBoolean checkoutDown = new AtomicBoolean();

        @Override
        public Map<String, Integer> available() {
            return Map.copyOf(stock);
        }

        @Override
        public UUID reserve(String userId, String productId, int quantity) {
            if (stock.getOrDefault(productId, 0) < quantity) {
                throw new ApiException(ErrorCode.SOLD_OUT);
            }
            stock.merge(productId, -quantity, Integer::sum);
            UUID id = UUID.randomUUID();
            holds.put(id, productId);
            return id;
        }

        @Override
        public void release(UUID reservationId) {
            released.add(reservationId);
        }

        @Override
        public void setPrice(String productId, long unitPrice) {
            prices.put(productId, unitPrice);
        }

        @Override
        public UUID checkout(String userId, String idempotencyKey, UUID reservationId) {
            if (checkoutDown.get()) {
                throw new ApiException(ErrorCode.UNAVAILABLE);
            }
            return checkouts.computeIfAbsent(idempotencyKey, key -> UUID.randomUUID());
        }

        @Override
        public OrderStatus status(String userId, UUID checkoutOrderId) {
            return statuses.getOrDefault(checkoutOrderId, OrderStatus.PENDING_PAYMENT);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        @Primary
        FakeBackend fakeBackend() {
            return new FakeBackend();
        }
    }

    @LocalServerPort int port;
    @Autowired FakeBackend backend;
    @Autowired JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void reset() {
        backend.stock.clear();
        List.of("avocado", "oranges", "cold-pressed-lime").forEach(id -> backend.stock.put(id, 5));
        backend.checkouts.clear();
        backend.released.clear();
        backend.checkoutDown.set(false);
    }

    @Test
    void listsProductsInCamelCaseWithStock() throws Exception {
        var popular = body(send("GET", "/api/v1/products?collection=popular", null, null), 200);

        assertThat(popular.valueStream().map(p -> p.get("name").asString()).toList())
                .containsExactly("Strawberries", "Avocado", "Oranges", "Lime juice");
        assertThat(popular.get(0).get("inStock").asBoolean()).isFalse();
        assertThat(popular.get(1).get("inStock").asBoolean()).isTrue();
        assertThat(popular.get(1).get("pricePaise").asLong()).isEqualTo(9500);
        assertThat(body(send("GET", "/api/v1/products?collection=featured", null, null), 200).size()).isEqualTo(3);
    }

    @Test
    void estimatesDelivery() throws Exception {
        assertThat(body(send("GET", "/api/v1/delivery-estimate?pincode=411001", null, null), 200)
                .get("serviceable").asBoolean()).isTrue();
        assertThat(body(send("GET", "/api/v1/delivery-estimate?pincode=560001", null, null), 200)
                .get("serviceable").asBoolean()).isFalse();
        body(send("GET", "/api/v1/delivery-estimate?pincode=12", null, null), 400);
    }

    @Test
    void keepsTheSessionInAProtectedCookieAndTheBasketPrivate() throws Exception {
        var created = send("POST", "/api/v1/baskets", null, null);
        String cookie = created.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(cookie).contains("HttpOnly", "Secure", "SameSite=Lax");
        String basket = "/api/v1/baskets/" + body(created, 200).get("id").asString();

        body(send("GET", basket, null, null), 404);
        body(send("GET", basket, session(), null), 404);
        body(send("GET", basket, value(cookie), null), 200);
    }

    @Test
    void pricesTheBasketAndRefusesMoreThanIsInStock() throws Exception {
        String session = session();
        String basket = basket(session);

        var two = body(put(session, basket, "avocado", 2), 200);
        assertThat(two.get("totalPaise").asLong()).isEqualTo(19000);

        var refused = body(put(session, basket, "avocado", 6), 409);
        assertThat(refused.get("message").asString()).isEqualTo("Only 5 of Avocado left.");
        body(put(session, basket, "avocado", 11), 400);
        body(put(session, basket, "nothing", 1), 404);
        assertThat(body(put(session, basket, "avocado", 0), 200).get("lines").size()).isZero();
    }

    @Test
    void ordersEveryLineOnceAndReportsThePayment() throws Exception {
        String session = session();
        String basket = basket(session);
        put(session, basket, "avocado", 2);
        put(session, basket, "oranges", 1);

        var order = body(order(session, basket, "key-1"), 200);
        assertThat(order.get("status").asString()).isEqualTo("PLACED");
        assertThat(order.get("totalPaise").asLong()).isEqualTo(27000);
        assertThat(order.get("isFinal").asBoolean()).isFalse();
        assertThat(backend.prices).containsEntry("avocado", 9500L);

        var repeated = body(order(session, basket, "key-1"), 200);
        assertThat(repeated.get("id")).isEqualTo(order.get("id"));
        assertThat(backend.checkouts).hasSize(2);
        body(send("GET", "/api/v1/baskets/" + basket, session, null), 404);

        backend.checkouts.values().forEach(id -> backend.statuses.put(id, OrderStatus.CONFIRMED));
        String path = "/api/v1/orders/" + order.get("id").asString();
        assertThat(body(send("GET", path, session, null), 200).get("status").asString()).isEqualTo("PACKED");
        body(send("GET", path, session(), null), 404);

        var events = send("GET", path + "/events", session, null);
        assertThat(events.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/event-stream");
        assertThat(events.body()).startsWith("retry: ").contains("\"isFinal\":true");
    }

    @Test
    void saysWhichLineWasNotPaidFor() throws Exception {
        String session = session();
        String basket = basket(session);
        put(session, basket, "avocado", 1);
        put(session, basket, "oranges", 1);
        String id = body(order(session, basket, "key-2"), 200).get("id").asString();

        backend.checkouts.forEach((key, checkout) -> backend.statuses.put(checkout,
                key.endsWith(":oranges") ? OrderStatus.CANCELLED : OrderStatus.CONFIRMED));
        var order = body(send("GET", "/api/v1/orders/" + id, session, null), 200);

        assertThat(order.get("totalPaise").asLong()).isEqualTo(9500);
        assertThat(order.get("message").asString()).startsWith("Payment failed for Oranges");

        backend.checkouts.values().forEach(checkout -> backend.statuses.put(checkout, OrderStatus.CANCELLED));
        var cancelled = body(send("GET", "/api/v1/orders/" + id, session, null), 200);
        assertThat(cancelled.get("isSuccess").asBoolean()).isFalse();
        assertThat(cancelled.get("totalPaise").asLong()).isZero();
    }

    @Test
    void ordersNothingWhenOneLineHasSoldOut() throws Exception {
        String session = session();
        String basket = basket(session);
        put(session, basket, "avocado", 1);
        put(session, basket, "oranges", 3);
        backend.stock.put("oranges", 0);

        var refused = body(order(session, basket, "key-3"), 409);

        assertThat(refused.get("message").asString()).isEqualTo("Oranges just sold out, so nothing was ordered.");
        assertThat(backend.released).hasSize(1);
        assertThat(backend.checkouts).isEmpty();
        assertThat(body(send("GET", "/api/v1/baskets/" + basket, session, null), 200).get("lines").size())
                .isEqualTo(2);
    }

    @Test
    void aRetryCarriesOnWhereAFailedAttemptStopped() throws Exception {
        String session = session();
        String basket = basket(session);
        put(session, basket, "avocado", 1);
        backend.checkoutDown.set(true);
        body(order(session, basket, "key-4"), 503);

        backend.checkoutDown.set(false);
        body(order(session, basket, "key-4"), 200);

        assertThat(backend.stock.get("avocado")).isEqualTo(4); // held once, not twice
        assertThat(backend.checkouts).hasSize(1);
    }

    @Test
    void doubleTapsMakeOneOrder() throws Exception {
        String session = session();
        String basket = basket(session);
        put(session, basket, "avocado", 1);

        var statuses = Concurrently.run(5, i -> () -> {
            try {
                return order(session, basket, "key-5").statusCode();
            } catch (IOException | InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });

        assertThat(statuses).contains(200).isSubsetOf(200, 404, 409);
        assertThat(backend.checkouts).hasSize(1);
        assertThat(backend.stock.get("avocado")).isEqualTo(4);
    }

    private String session() throws Exception {
        return value(send("POST", "/api/v1/baskets", null, null).headers().firstValue("Set-Cookie").orElseThrow());
    }

    private static String value(String setCookie) {
        return setCookie.substring(0, setCookie.indexOf(';'));
    }

    private String basket(String session) throws Exception {
        return body(send("POST", "/api/v1/baskets", session, null), 200).get("id").asString();
    }

    private HttpResponse<String> put(String session, String basket, String product, int quantity) throws Exception {
        return send("PUT", "/api/v1/baskets/" + basket + "/items/" + product, session,
                "{\"quantity\":" + quantity + "}");
    }

    private HttpResponse<String> order(String session, String basket, String key)
            throws IOException, InterruptedException {
        var request = request("POST", "/api/v1/orders", session,
                "{\"basketId\":\"" + basket + "\",\"addressId\":\"default\"}").header("Idempotency-Key", key);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> send(String method, String path, String session, String body)
            throws IOException, InterruptedException {
        return http.send(request(method, path, session, body).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String method, String path, String session, String body) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        return session == null ? request : request.header("Cookie", session);
    }

    private JsonNode body(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return json.readTree(response.body());
    }
}
