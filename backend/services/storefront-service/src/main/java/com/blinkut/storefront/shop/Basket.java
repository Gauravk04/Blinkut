package com.blinkut.storefront.shop;

import java.util.List;
import java.util.UUID;

/** A basket as the website sees it, priced by the server. */
public record Basket(UUID id, List<Line> lines, long totalPaise) {
    public record Line(String productId, int quantity) {}
}
