package com.blinkut.storefront.shop;

import java.util.UUID;

/**
 * An order as the website shows it. The server decides the wording and the flags, so the website holds
 * no rules about statuses. isFinal means nothing more will change.
 */
public record Order(
        UUID id, Status status, long totalPaise, int etaMinutes, String title, String message,
        boolean isSuccess, boolean isFinal) {
    public enum Status {
        PLACED,
        PACKED,
        CANCELLED
    }
}
