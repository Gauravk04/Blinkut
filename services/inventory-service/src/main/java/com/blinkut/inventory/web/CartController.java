package com.blinkut.inventory.web;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import com.blinkut.inventory.domain.Reservation;
import com.blinkut.inventory.domain.ReservationService;
import com.blinkut.inventory.domain.StockKey;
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
    record ReserveRequest(
            @NotBlank @Size(max = 64) String storeId,
            @NotBlank @Size(max = 64) String productId,
            @Min(1) @Max(100) int qty) {}

    record ReserveResponse(UUID reservationId, Instant expiresAt) {}

    private final ReservationService service;
    private final AdmissionGate gate;

    CartController(ReservationService service, AdmissionGate gate) {
        this.service = service;
        this.gate = gate;
    }

    @RequiresPermission(Permission.CART_RESERVE)
    @PostMapping("/api/cart/reserve")
    ReserveResponse reserve(@Valid @RequestBody ReserveRequest request, @AuthenticationPrincipal Jwt user) {
        var stock = new StockKey(request.storeId(), request.productId());
        gate.admit(stock, user.getSubject());
        try {
            Reservation reservation = service.reserve(stock, user.getSubject(), request.qty());
            return new ReserveResponse(reservation.id(), reservation.expiresAt());
        } catch (ApiException e) {
            // Only a refused single unit proves there is nothing left for anyone.
            if (e.code() == ErrorCode.SOLD_OUT && request.qty() == 1) {
                gate.markSoldOut(stock);
            }
            throw e;
        }
    }
}
