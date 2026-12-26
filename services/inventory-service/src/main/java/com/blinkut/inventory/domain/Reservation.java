package com.blinkut.inventory.domain;

import java.time.Instant;
import java.util.UUID;

public record Reservation(
        UUID id, StockKey stock, String userId, int qty, ReservationStatus status, Instant expiresAt) {}
