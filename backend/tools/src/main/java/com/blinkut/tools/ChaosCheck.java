package com.blinkut.tools;

import com.blinkut.common.events.Topic;
import com.blinkut.contracts.order.OrderStatus;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;

/**
 * Kills the consumers in the middle of a sale and shows that nothing is lost or applied twice.
 * Runs against the local Compose stack only, and only reads from its database.
 */
public class ChaosCheck {
    private static final String STORE = "chaos";
    private static final int USERS = 40;
    private static final int STOCK = USERS;
    private static final String NOTIFICATION_WORKER = "notification-worker";
    private static final List<String> CONSUMERS = List.of(NOTIFICATION_WORKER, "catalog-service");
    private static final String GROUP = NOTIFICATION_WORKER;
    private static final String TOPIC = Topic.ORDER_EVENTS.topicName();
    // The broker keeps a killed consumer in its group until the session times out.
    private static final Duration GROUP_LIMIT = Duration.ofSeconds(90);
    private static final Duration RECOVERY_LIMIT = Duration.ofSeconds(90);
    private static final Duration IN_FLIGHT = Duration.ofSeconds(1);

    private final Shop shop;
    private final Compose compose;
    private final ApiClient json;

    ChaosCheck(Shop shop, Compose compose, ApiClient json) {
        this.shop = shop;
        this.compose = compose;
        this.json = json;
    }

    void run() {
        var product = Shop.newProductId();
        var users = shop.seed(STORE, product, STOCK, USERS);
        int half = USERS / 2;
        var orders = new ArrayList<Optional<Shop.FinishedOrder>>();
        // An interrupted run (Ctrl-C) skips "finally", so the consumers are also restarted on shutdown.
        var restartOnExit = new Thread(this::restartConsumers);
        Runtime.getRuntime().addShutdownHook(restartOnExit);
        try {
            try (var pool = Executors.newFixedThreadPool(USERS)) {
                orders.addAll(Shop.results(users.subList(0, half).stream()
                        .map(user -> pool.submit(() -> shop.buy(user, STORE, product)))
                        .toList()));
                var firstIds = Shop.ids(orders);
                Checks.require(!firstIds.isEmpty(), () -> "the first shoppers bought nothing");
                Checks.waitFor(RECOVERY_LIMIT, () -> notifications(firstIds).size() == firstIds.size(),
                        "the first orders were never notified");
                System.out.println("first " + firstIds.size() + " orders notified");
                var second = users.subList(half, USERS).stream()
                        .map(user -> pool.submit(() -> shop.buy(user, STORE, product)))
                        .toList();
                Checks.sleep(IN_FLIGHT);
                compose.run(Stream.concat(Stream.of("kill"), CONSUMERS.stream()).toList());
                System.out.println("killed " + String.join(" and ", CONSUMERS) + " with orders in flight");
                orders.addAll(Shop.results(second));
            }

            var orderIds = Shop.ids(orders);
            int missed = orderIds.size() - notifications(orderIds).size();
            System.out.println("sale finished with them down: " + Shop.outcomes(orders) + "; " + missed + " of "
                    + orderIds.size() + " orders not notified");
            Checks.require(missed > 0, () -> "the consumers missed nothing, so this run proves nothing");

            Checks.waitFor(GROUP_LIMIT, this::rewindGroup, "could not rewind the consumer group");
            long queued = lag();
            Checks.require(queued > orderIds.size(),
                    () -> "only " + queued + " events queued, so the rewind did not take effect");
            System.out.println("rewound " + GROUP + " to the start of " + TOPIC + ": " + queued
                    + " events to be delivered again");
        } finally {
            restartConsumers();
            Runtime.getRuntime().removeShutdownHook(restartOnExit);
        }

        long started = System.nanoTime();
        Checks.waitFor(RECOVERY_LIMIT, () -> lag() == 0, "the consumer never caught up");
        System.out.println("backlog cleared " + Checks.secondsSince(started) + " after the services were healthy again");
        var orderIds = Shop.ids(orders);
        var counts = notifications(orderIds);
        Checks.require(counts.size() == orderIds.size(), () -> "some orders were never notified");
        var repeated = counts.entrySet().stream()
                .filter(entry -> entry.getValue() != 1)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        Checks.require(repeated.isEmpty(), () -> "notified more than once: " + repeated);
        int left = STOCK - Math.toIntExact(Shop.count(orders, OrderStatus.CONFIRMED));
        System.out.println("catalog showed " + left + " left after "
                + shop.awaitCatalog(users.getFirst(), STORE, product, left));
        System.out.println("PASS: nothing lost, nothing applied twice");
    }

    private void restartConsumers() {
        compose.run(Stream.concat(Stream.of("up", "-d", "--wait", "--no-deps", "--no-recreate"), CONSUMERS.stream())
                .toList());
    }

    /** Notification count per order, read straight from the database. */
    private Map<UUID, Integer> notifications(List<UUID> orderIds) {
        // Only parsed UUIDs reach the query.
        var listed = orderIds.stream().map(id -> "'" + id + "'").collect(Collectors.joining(","));
        var query = "SELECT order_id, count(*) FROM notification.notification WHERE order_id IN (" + listed
                + ") GROUP BY order_id";
        return compose.run(List.of("exec", "-T", "postgres", "psql", "-U", "blinkut", "-d", "blinkut", "-At",
                        "-F", " ", "-c", query))
                .lines()
                .map(line -> line.split(" "))
                .collect(Collectors.toMap(row -> UUID.fromString(row[0]), row -> Integer.parseInt(row[1])));
    }

    private JsonNode rpkGroup(String... arguments) {
        var command = new ArrayList<>(List.of("exec", "-T", "redpanda", "rpk", "group"));
        command.addAll(List.of(arguments));
        command.addAll(List.of("--format", "json"));
        return json.parse(compose.run(command));
    }

    /** Events the group has yet to handle. */
    private long lag() {
        return rpkGroup("describe", GROUP).required(0).required("total_lag").asLong();
    }

    /** Moves the group back to the first event, which the broker allows only once the group is empty. */
    private boolean rewindGroup() {
        // rpk exits with 0 even when the broker refuses, so look at each partition's result.
        var partitions = rpkGroup("seek", GROUP, "--to", "start", "--topics", TOPIC);
        Checks.require(partitions.isArray(), () -> "unexpected rpk output: " + partitions);
        return partitions.valueStream().allMatch(partition -> partition.path("error").asString("").isEmpty());
    }
}
