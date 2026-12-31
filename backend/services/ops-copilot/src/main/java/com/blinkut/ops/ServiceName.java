package com.blinkut.ops;

import java.util.Arrays;
import java.util.stream.Collectors;

/** The services whose logs can be read, by their Compose service name. */
public enum ServiceName {
    GATEWAY("gateway"),
    INVENTORY("inventory-service"),
    CHECKOUT("checkout-service"),
    PAYMENT_MOCK("payment-mock"),
    CATALOG("catalog-service"),
    NOTIFICATION("notification-worker"),
    STOREFRONT("storefront-service");

    private final String label;

    ServiceName(String label) {
        this.label = label;
    }

    String label() {
        return label;
    }

    /** A LogQL regular expression matching any of them, which keeps infrastructure logs out. */
    static String anyLabel() {
        return Arrays.stream(values()).map(ServiceName::label).collect(Collectors.joining("|"));
    }
}
