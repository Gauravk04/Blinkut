package com.blinkut.storefront.web;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.PublicEndpoint;
import com.blinkut.storefront.shop.Order;
import com.blinkut.storefront.shop.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

@RestController
class OrderController {
    private static final int MAX_KEY_LENGTH = 100;
    private static final Duration EVENT_INTERVAL = Duration.ofMillis(1500);

    record OrderRequest(@NotNull UUID basketId, @NotBlank @Size(max = 64) String addressId) {}

    private final OrderService orders;
    private final Session session;
    private final JsonMapper json;

    OrderController(OrderService orders, Session session, JsonMapper json) {
        this.orders = orders;
        this.session = session;
        this.json = json;
    }

    @PublicEndpoint
    @PostMapping("/api/v1/orders")
    Order place(@Valid @RequestBody OrderRequest body, @RequestHeader("Idempotency-Key") String key,
            HttpServletRequest request) {
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        return orders.place(shopper(request), body.basketId(), body.addressId(), key);
    }

    @PublicEndpoint
    @GetMapping("/api/v1/orders/{id}")
    Order get(@PathVariable UUID id, HttpServletRequest request) {
        return orders.get(shopper(request), id);
    }

    /**
     * Server-sent events: one event, then the stream ends and the browser asks again after the retry
     * time. No connection or thread is held while an order waits.
     */
    @PublicEndpoint
    @GetMapping(path = "/api/v1/orders/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    String events(@PathVariable UUID id, HttpServletRequest request) {
        return "retry: " + EVENT_INTERVAL.toMillis() + "\ndata: "
                + json.writeValueAsString(orders.get(shopper(request), id)) + "\n\n";
    }

    private String shopper(HttpServletRequest request) {
        return session.userId(request).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }
}
