package com.blinkut.tools;

import com.blinkut.contracts.order.OrderStatus;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;

/** End-to-end check of reserve, checkout and payment against a running stack. */
public class E2eCheck {
    private static final String STORE = "e2e";
    private static final int STOCK = 20;
    private static final int USERS = 60;

    private final Shop shop;

    E2eCheck(Shop shop) {
        this.shop = shop;
    }

    void run() {
        var product = Shop.newProductId();
        var users = shop.seed(STORE, product, STOCK, USERS);
        System.out.println("catalog showed the seeded stock after "
                + shop.awaitCatalog(users.getFirst(), STORE, product, STOCK));
        long started = System.nanoTime();
        List<Optional<Shop.FinishedOrder>> orders;
        try (var pool = Executors.newFixedThreadPool(USERS)) {
            orders = Shop.results(users.stream()
                    .map(user -> pool.submit(() -> shop.buy(user, STORE, product)))
                    .toList());
        }
        System.out.println(Shop.outcomes(orders) + " in " + Checks.secondsSince(started));
        Checks.require(Shop.ids(orders).size() == STOCK, () -> "reservations differ from stock");
        Checks.require(Shop.count(orders, OrderStatus.REFUNDED) == 0, () -> "unexpected refunds");
        int left = STOCK - Math.toIntExact(Shop.count(orders, OrderStatus.CONFIRMED));
        System.out.println("catalog showed " + left + " left after "
                + shop.awaitCatalog(users.getFirst(), STORE, product, left));
        System.out.println("PASS");
    }
}
