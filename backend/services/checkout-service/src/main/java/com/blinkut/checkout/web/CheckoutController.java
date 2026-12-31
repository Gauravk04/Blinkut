package com.blinkut.checkout.web;

import com.blinkut.checkout.domain.CheckoutSaga;
import com.blinkut.checkout.domain.CheckoutService;
import com.blinkut.checkout.domain.Order;
import com.blinkut.checkout.domain.OrderRepository;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CheckoutController {
    private static final int MAX_KEY_LENGTH = 200;

    record CheckoutRequest(@NotNull UUID reservationId) {}

    private final CheckoutService checkout;
    private final CheckoutSaga saga;
    private final OrderRepository orders;

    CheckoutController(CheckoutService checkout, CheckoutSaga saga, OrderRepository orders) {
        this.checkout = checkout;
        this.saga = saga;
        this.orders = orders;
    }

    @RequiresPermission(Permission.CHECKOUT_CREATE)
    @PostMapping("/api/checkout")
    OrderResponse checkout(@Valid @RequestBody CheckoutRequest request,
            @RequestHeader("Idempotency-Key") String key, @AuthenticationPrincipal Jwt user) {
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        Order order = checkout.checkout(user.getSubject(), key, request.reservationId());
        saga.trigger(order.id());
        return OrderResponse.of(order);
    }

    @RequiresPermission(Permission.ORDER_READ)
    @GetMapping("/api/orders/{id}")
    OrderResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt user) {
        return orders.find(id)
                .filter(o -> Objects.equals(o.userId(), user.getSubject())) // others' orders look absent
                .map(OrderResponse::of)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }
}
