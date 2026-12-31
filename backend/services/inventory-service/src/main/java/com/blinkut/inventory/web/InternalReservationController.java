package com.blinkut.inventory.web;

import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import com.blinkut.inventory.domain.Reservation;
import com.blinkut.inventory.domain.ReservationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Used by the checkout saga. Needs a service token. Every call is safe to repeat. */
@RestController
@RequestMapping("/internal/reservations/{id}")
class InternalReservationController {
    record HoldRequest(@NotBlank String userId, @Min(1) @Max(3600) long seconds) {}

    record HoldResponse(String storeId, String productId, int qty) {}

    record ConfirmResponse(boolean confirmed) {}

    record ReleaseResponse(boolean released) {}

    private final ReservationService service;

    InternalReservationController(ReservationService service) {
        this.service = service;
    }

    @RequiresPermission(Permission.RESERVATION_MANAGE)
    @PostMapping("/hold")
    HoldResponse hold(@PathVariable UUID id, @Valid @RequestBody HoldRequest request) {
        Reservation r = service.holdForCheckout(id, request.userId(), Duration.ofSeconds(request.seconds()));
        return new HoldResponse(r.stock().storeId(), r.stock().productId(), r.qty());
    }

    @RequiresPermission(Permission.RESERVATION_MANAGE)
    @PostMapping("/confirm")
    ConfirmResponse confirm(@PathVariable UUID id) {
        return new ConfirmResponse(service.confirm(id));
    }

    @RequiresPermission(Permission.RESERVATION_MANAGE)
    @PostMapping("/release")
    ReleaseResponse release(@PathVariable UUID id) {
        return new ReleaseResponse(service.release(id));
    }
}
