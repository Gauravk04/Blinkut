package com.blinkut.checkout.web;

import com.blinkut.checkout.domain.CheckoutProperties;
import com.blinkut.checkout.domain.CheckoutSaga;
import com.blinkut.checkout.domain.OrderRepository;
import com.blinkut.checkout.domain.OrderService;
import com.blinkut.common.idempotency.IdempotencyExecutor;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.HmacSigner;
import com.blinkut.common.web.PublicEndpoint;
import com.blinkut.contracts.order.OrderStatus;
import com.blinkut.contracts.payment.PaymentWebhook;
import java.time.Clock;
import java.util.UUID;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Open to the internet: the signature over the raw body is the authentication. */
@RestController
class PaymentWebhookController {
    record Accepted(UUID orderId, OrderStatus status) {}

    private record Ref(UUID orderId) {}

    private final HmacSigner signer;
    private final JsonMapper json;
    private final IdempotencyExecutor idempotency;
    private final OrderService orderService;
    private final OrderRepository orders;
    private final CheckoutSaga saga;

    PaymentWebhookController(CheckoutProperties properties, JsonMapper json, IdempotencyExecutor idempotency,
            OrderService orderService, OrderRepository orders, CheckoutSaga saga) {
        this.signer = new HmacSigner(
                properties.webhookSecret(), properties.webhookTolerance(), Clock.systemUTC());
        this.json = json;
        this.idempotency = idempotency;
        this.orderService = orderService;
        this.orders = orders;
        this.saga = saga;
    }

    @PublicEndpoint
    @PostMapping("/api/payments/webhook")
    Accepted receive(@RequestBody byte[] body,
            @RequestHeader(name = "X-Signature", required = false) String signature) {
        if (!signer.verify(body, signature)) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED);
        }
        PaymentWebhook payment = parse(body);
        idempotency.execute("payment-webhook", payment.eventId(), payment, Ref.class, () -> {
            orderService.applyPayment(payment);
            return new Ref(payment.orderId());
        });
        saga.trigger(payment.orderId());
        return new Accepted(payment.orderId(), orders.find(payment.orderId()).orElseThrow().status());
    }

    private PaymentWebhook parse(byte[] body) {
        try {
            PaymentWebhook payment = json.readValue(body, PaymentWebhook.class);
            if (payment.eventId() == null || payment.type() == null || payment.orderId() == null) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED);
            }
            return payment;
        } catch (JacksonException e) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
    }
}
