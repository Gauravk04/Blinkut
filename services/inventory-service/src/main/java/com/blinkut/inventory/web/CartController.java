package com.blinkut.inventory.web;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import com.blinkut.inventory.domain.GeoPoint;
import com.blinkut.inventory.domain.Reservation;
import com.blinkut.inventory.domain.ReservationService;
import com.blinkut.inventory.domain.StockKey;
import com.blinkut.inventory.domain.StoreRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CartController {
    /** location is optional: with it, a sold-out store is replaced by the nearest one with stock. */
    record ReserveRequest(
            @NotBlank @Size(max = 64) String storeId,
            @NotBlank @Size(max = 64) String productId,
            @Min(1) @Max(100) int qty,
            @Valid LocationRequest location) {}

    record ReserveResponse(UUID reservationId, Instant expiresAt, String storeId) {}

    private final ReservationService service;
    private final AdmissionGate gate;
    private final StoreRepository stores;

    CartController(ReservationService service, AdmissionGate gate, StoreRepository stores) {
        this.service = service;
        this.gate = gate;
        this.stores = stores;
    }

    @RequiresPermission(Permission.CART_RESERVE)
    @PostMapping("/api/cart/reserve")
    ReserveResponse reserve(@Valid @RequestBody ReserveRequest request, @AuthenticationPrincipal Jwt user) {
        var stock = new StockKey(request.storeId(), request.productId());
        try {
            return reserveAt(stock, user.getSubject(), request.qty());
        } catch (ApiException e) {
            if (e.code() != ErrorCode.SOLD_OUT || request.location() == null) {
                throw e;
            }
            return reserveNearby(stock, request.location().toPoint(), user.getSubject(), request.qty(), e);
        }
    }

    private ReserveResponse reserveNearby(StockKey soldOut, GeoPoint from, String userId, int qty,
            ApiException refusal) {
        for (String storeId : stores.nearestWithStock(soldOut, from, qty)) {
            try {
                return reserveAt(new StockKey(storeId, soldOut.productId()), userId, qty);
            } catch (ApiException e) {
                if (e.code() != ErrorCode.SOLD_OUT) {
                    throw e;
                }
            }
        }
        throw refusal;
    }

    private ReserveResponse reserveAt(StockKey stock, String userId, int qty) {
        gate.admit(stock, userId);
        try {
            Reservation reservation = service.reserve(stock, userId, qty);
            return new ReserveResponse(reservation.id(), reservation.expiresAt(), stock.storeId());
        } catch (ApiException e) {
            // Only a refused single unit proves there is nothing left for anyone.
            if (e.code() == ErrorCode.SOLD_OUT && qty == 1) {
                gate.markSoldOut(stock);
            }
            throw e;
        }
    }
}
