package com.blinkut.inventory.web;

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

    CartController(ReservationService service) {
        this.service = service;
    }

    @RequiresPermission(Permission.CART_RESERVE)
    @PostMapping("/api/cart/reserve")
    ReserveResponse reserve(@Valid @RequestBody ReserveRequest request, @AuthenticationPrincipal Jwt user) {
        Reservation reservation = service.reserve(
                new StockKey(request.storeId(), request.productId()), user.getSubject(), request.qty());
        return new ReserveResponse(reservation.id(), reservation.expiresAt());
    }
}
