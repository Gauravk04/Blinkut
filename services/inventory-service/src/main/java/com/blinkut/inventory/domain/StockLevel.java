package com.blinkut.inventory.domain;

/** version grows with every change, so consumers can ignore older events. */
public record StockLevel(int available, long version) {}
