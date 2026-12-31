package com.blinkut.storefront.web;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.PublicEndpoint;
import com.blinkut.storefront.shop.Basket;
import com.blinkut.storefront.shop.BasketService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class BasketController {
    record QuantityRequest(@Min(0) int quantity) {}

    private final BasketService baskets;
    private final Session session;

    BasketController(BasketService baskets, Session session) {
        this.baskets = baskets;
        this.session = session;
    }

    @PublicEndpoint
    @PostMapping("/api/v1/baskets")
    Basket create(HttpServletRequest request, HttpServletResponse response) {
        return baskets.create(session.open(request, response));
    }

    @PublicEndpoint
    @GetMapping("/api/v1/baskets/{id}")
    Basket get(@PathVariable UUID id, HttpServletRequest request) {
        return baskets.get(shopper(request), id);
    }

    @PublicEndpoint
    @PutMapping("/api/v1/baskets/{id}/items/{productId}")
    Basket setQuantity(@PathVariable UUID id, @PathVariable String productId,
            @Valid @RequestBody QuantityRequest body, HttpServletRequest request) {
        return baskets.setQuantity(shopper(request), id, productId, body.quantity());
    }

    /** Without a session there is no basket of one's own to find. */
    private String shopper(HttpServletRequest request) {
        return session.userId(request).orElseThrow(
                () -> new ApiException(ErrorCode.NOT_FOUND, "That basket is no longer available."));
    }
}
