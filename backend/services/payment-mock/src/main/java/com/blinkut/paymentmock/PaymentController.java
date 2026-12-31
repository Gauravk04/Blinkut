package com.blinkut.paymentmock;

import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import com.blinkut.contracts.payment.PaymentState;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/payments")
class PaymentController {
    record ChargeRequest(@NotNull UUID orderId, @Min(1) long amount) {}

    record StateResponse(PaymentState state) {}

    private final Payments payments;

    PaymentController(Payments payments) {
        this.payments = payments;
    }

    @RequiresPermission(Permission.PAYMENT_MANAGE)
    @PostMapping
    StateResponse charge(@Valid @RequestBody ChargeRequest request) {
        return new StateResponse(payments.charge(request.orderId(), request.amount()));
    }

    @RequiresPermission(Permission.PAYMENT_MANAGE)
    @GetMapping("/{orderId}")
    StateResponse state(@PathVariable UUID orderId) {
        return new StateResponse(payments.state(orderId));
    }

    @RequiresPermission(Permission.PAYMENT_MANAGE)
    @PostMapping("/{orderId}/refund")
    StateResponse refund(@PathVariable UUID orderId) {
        payments.refund(orderId);
        return new StateResponse(payments.state(orderId));
    }
}
