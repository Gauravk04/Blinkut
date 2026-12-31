package com.blinkut.storefront.client;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.ServiceClients;
import com.blinkut.common.web.TokenService;
import com.blinkut.contracts.order.OrderStatus;
import com.blinkut.storefront.StorefrontProperties;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;

/** Calls the services as the shopper would, so stock and payment follow the same rules as any sale. */
@Component
class HttpBackend implements Backend {
    private static final String SERVICE_NAME = "storefront-service";
    private static final Duration RETRY_AFTER = Duration.ofSeconds(2);

    @JsonNaming(SnakeCaseStrategy.class)
    private record ReserveRequest(String storeId, String productId, int qty) {}

    @JsonNaming(SnakeCaseStrategy.class)
    private record ReserveResponse(UUID reservationId) {}

    @JsonNaming(SnakeCaseStrategy.class)
    private record PriceRequest(long unitPrice) {}

    @JsonNaming(SnakeCaseStrategy.class)
    private record CheckoutRequest(UUID reservationId) {}

    private record CheckoutOrder(UUID id, OrderStatus status) {}

    @JsonNaming(SnakeCaseStrategy.class)
    private record ProductStock(String productId, int available) {}

    private record StoreProducts(List<ProductStock> products) {}

    private final RestClient inventory;
    private final RestClient checkout;
    private final RestClient catalog;
    private final TokenService tokens;
    private final String storeId;

    HttpBackend(ServiceClients clients, TokenService tokens, StorefrontProperties properties) {
        this.inventory = clients.create(properties.inventoryUrl(), properties.callTimeout());
        this.checkout = clients.create(properties.checkoutUrl(), properties.callTimeout());
        this.catalog = clients.create(properties.catalogUrl(), properties.callTimeout());
        this.tokens = tokens;
        this.storeId = properties.storeId();
    }

    @Override
    public Map<String, Integer> available() {
        return call(() -> catalog.get()
                .uri("/api/stores/{store}/products", storeId)
                .header(HttpHeaders.AUTHORIZATION, shopper(SERVICE_NAME))
                .retrieve().body(StoreProducts.class))
                .products().stream()
                .collect(Collectors.toMap(ProductStock::productId, ProductStock::available));
    }

    @Override
    public UUID reserve(String userId, String productId, int quantity) {
        return call(() -> inventory.post()
                .uri("/api/cart/reserve")
                .header(HttpHeaders.AUTHORIZATION, shopper(userId))
                .body(new ReserveRequest(storeId, productId, quantity))
                .retrieve().body(ReserveResponse.class))
                .reservationId();
    }

    @Override
    public void release(UUID reservationId) {
        call(() -> inventory.post()
                .uri("/internal/reservations/{id}/release", reservationId)
                .header(HttpHeaders.AUTHORIZATION, service())
                .retrieve().toBodilessEntity());
    }

    @Override
    public void setPrice(String productId, long unitPrice) {
        call(() -> checkout.put()
                .uri("/internal/prices/{product}", productId)
                .header(HttpHeaders.AUTHORIZATION, service())
                .body(new PriceRequest(unitPrice))
                .retrieve().toBodilessEntity());
    }

    @Override
    public UUID checkout(String userId, String idempotencyKey, UUID reservationId) {
        return call(() -> checkout.post()
                .uri("/api/checkout")
                .header(HttpHeaders.AUTHORIZATION, shopper(userId))
                .header("Idempotency-Key", idempotencyKey)
                .body(new CheckoutRequest(reservationId))
                .retrieve().body(CheckoutOrder.class))
                .id();
    }

    @Override
    public OrderStatus status(String userId, UUID checkoutOrderId) {
        return call(() -> checkout.get()
                .uri("/api/orders/{id}", checkoutOrderId)
                .header(HttpHeaders.AUTHORIZATION, shopper(userId))
                .retrieve().body(CheckoutOrder.class))
                .status();
    }

    private String shopper(String userId) {
        return "Bearer " + tokens.issue(userId);
    }

    private String service() {
        return "Bearer " + tokens.issueForService(SERVICE_NAME);
    }

    /** Turns a service's refusal into the matching error for the website. */
    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpClientErrorException.Conflict e) {
            throw new ApiException(ErrorCode.SOLD_OUT);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new ApiException(ErrorCode.OVERLOADED, RETRY_AFTER);
        } catch (RestClientException e) {
            throw new ApiException(ErrorCode.UNAVAILABLE, RETRY_AFTER);
        }
    }
}
