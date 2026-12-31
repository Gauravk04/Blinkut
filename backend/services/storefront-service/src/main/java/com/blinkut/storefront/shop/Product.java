package com.blinkut.storefront.shop;

/** A product on sale. theme, model and displayWord only tell the website how to draw it. */
public record Product(
        String id, String name, String shortName, String description, long pricePaise, String unit,
        String imageUrl, String theme, String model, String displayWord, int maxPerOrder) {}
