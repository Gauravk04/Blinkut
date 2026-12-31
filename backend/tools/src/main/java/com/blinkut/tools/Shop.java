package com.blinkut.tools;

import com.blinkut.contracts.order.OrderStatus;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;

/** Shoppers talking to the gateway, shared by the end-to-end and chaos checks. */
public class Shop {
    private static final String GATEWAY = "http://localhost:8080";
    private static final Duration CATALOG_LIMIT = Duration.ofSeconds(10);
    private static final Duration CATALOG_POLL = Duration.ofMillis(200); // stays under the per-user rate limit
    private static final Duration ORDER_LIMIT = Duration.ofSeconds(120);
    private static final Duration ORDER_POLL = Duration.ofMillis(500);
    private static final Set<OrderStatus> FINISHED =
            EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED, OrderStatus.REFUNDED);
    private static final String SOLD_OUT = "SOLD_OUT";
    private static final String WEBSITE_STORE = "web"; // the storefront's default store

    /** A registered user, by the token the gateway accepts. */
    public record Shopper(String token) {}

    /** An order that reached a final state. */
    public record FinishedOrder(UUID id, OrderStatus status) {}

    private final ApiClient api;

    Shop(ApiClient api) {
        this.api = api;
    }

    static String newProductId() {
        return "p-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Puts stock of a product on sale and registers users who can buy it. */
    List<Shopper> seed(String store, String product, int stock, int users) {
        var setup = api.post(GATEWAY + "/api/eval/setup",
                        Map.of("store_id", store, "product_id", product, "stock", stock, "users", users), Map.of())
                .expect(HttpStatus.OK);
        var shoppers = new ArrayList<Shopper>();
        setup.required("users").forEach(user -> shoppers.add(new Shopper(user.required("token").asString())));
        return shoppers;
    }

    /** Puts every product the website sells on sale in its store. */
    void stockWebsite(int units) {
        for (String collection : List.of("featured", "popular")) {
            api.get(GATEWAY + "/api/v1/products?collection=" + collection, Map.of())
                    .expect(HttpStatus.OK)
                    .forEach(product -> {
                        String id = product.required("id").asString();
                        seed(WEBSITE_STORE, id, units, 0);
                        System.out.println(id + ": " + units);
                    });
        }
    }

    /** Reserves and checks out one unit; returns the finished order, or empty when sold out. */
    Optional<FinishedOrder> buy(Shopper shopper, String store, String product) {
        var auth = ApiClient.bearer(shopper.token());
        var reservation = api.post(GATEWAY + "/api/cart/reserve",
                Map.of("store_id", store, "product_id", product, "qty", 1), auth);
        if (reservation.status() == HttpStatus.CONFLICT.value()) {
            return Optional.empty();
        }
        var headers = new HashMap<>(auth);
        headers.put("Idempotency-Key", UUID.randomUUID().toString());
        var body = Map.of("reservation_id",
                reservation.expect(HttpStatus.OK).required("reservation_id").asString());
        UUID id = orderId(api.post(GATEWAY + "/api/checkout", body, headers));
        UUID repeated = orderId(api.post(GATEWAY + "/api/checkout", body, headers));
        Checks.require(repeated.equals(id), () -> "repeat created another order " + repeated);

        long deadline = System.nanoTime() + ORDER_LIMIT.toNanos();
        while (System.nanoTime() < deadline) {
            var order = api.get(GATEWAY + "/api/orders/" + id, auth).expect(HttpStatus.OK);
            var status = OrderStatus.valueOf(order.required("status").asString());
            if (FINISHED.contains(status)) {
                return Optional.of(new FinishedOrder(id, status));
            }
            Checks.sleep(ORDER_POLL);
        }
        throw new AssertionError("order " + id + " never finished");
    }

    private static UUID orderId(ApiClient.Response order) {
        return UUID.fromString(order.expect(HttpStatus.OK).required("id").asString());
    }

    /** Waits until the catalog shows the expected stock; returns how long that took, for printing. */
    String awaitCatalog(Shopper shopper, String store, String product, int expected) {
        long started = System.nanoTime();
        var url = GATEWAY + "/api/stores/" + store + "/products";
        String last = null;
        while (System.nanoTime() - started < CATALOG_LIMIT.toNanos()) {
            var body = api.get(url, ApiClient.bearer(shopper.token())).expect(HttpStatus.OK);
            var available = body.required("products").valueStream().collect(Collectors.toMap(
                    p -> p.required("product_id").asString(), p -> p.required("available").asInt()));
            if (Objects.equals(available.get(product), expected)) {
                return Checks.secondsSince(started);
            }
            last = body.toString();
            Checks.sleep(CATALOG_POLL);
        }
        throw new AssertionError("catalog never showed " + expected + ": " + last);
    }

    /** How many orders ended in each status, and how many shoppers found the product sold out. */
    static Map<String, Long> outcomes(List<Optional<FinishedOrder>> orders) {
        return orders.stream().collect(Collectors.groupingBy(
                order -> order.map(o -> o.status().name()).orElse(SOLD_OUT), Collectors.counting()));
    }

    static long count(List<Optional<FinishedOrder>> orders, OrderStatus status) {
        return orders.stream().flatMap(Optional::stream).filter(order -> order.status() == status).count();
    }

    static List<UUID> ids(List<Optional<FinishedOrder>> orders) {
        return orders.stream().flatMap(Optional::stream).map(FinishedOrder::id).toList();
    }

    static <T> List<T> results(List<Future<T>> futures) {
        var results = new ArrayList<T>();
        for (var future : futures) {
            try {
                results.add(future.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", e);
            } catch (ExecutionException e) {
                throw new IllegalStateException("a shopper failed", e.getCause());
            }
        }
        return results;
    }
}
