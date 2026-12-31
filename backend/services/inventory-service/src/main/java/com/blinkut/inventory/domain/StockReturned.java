package com.blinkut.inventory.domain;

/** Stock became available again: a release, an expiry or a new seed. */
public record StockReturned(StockKey stock) {}
