package com.blinkut.storefront.web;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.PublicEndpoint;
import com.blinkut.storefront.StorefrontProperties;
import com.blinkut.storefront.client.Backend;
import com.blinkut.storefront.shop.Product;
import com.blinkut.storefront.shop.ProductRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProductController {
    private static final Logger log = LoggerFactory.getLogger(ProductController.class);

    record ProductView(String id, String slug, String name, String description, long pricePaise, String unit,
            String imageUrl, String theme, String model, String displayWord, boolean inStock, int maxPerOrder) {}

    record DeliveryEstimate(boolean serviceable, int etaMinutes) {}

    private final ProductRepository products;
    private final Backend backend;
    private final StorefrontProperties properties;

    ProductController(ProductRepository products, Backend backend, StorefrontProperties properties) {
        this.products = products;
        this.backend = backend;
        this.properties = properties;
    }

    @PublicEndpoint
    @GetMapping(path = "/api/v1/products", params = "collection=featured")
    List<ProductView> featured() {
        Map<String, Integer> stock = stock();
        return products.featured().stream()
                .map(p -> view(p, p.name(), p.model(), p.displayWord(), stock))
                .toList();
    }

    @PublicEndpoint
    @GetMapping(path = "/api/v1/products", params = "collection=popular")
    List<ProductView> popular() {
        Map<String, Integer> stock = stock();
        return products.popular().stream()
                .map(p -> view(p, p.shortName() == null ? p.name() : p.shortName(), null, null, stock))
                .toList();
    }

    @PublicEndpoint
    @GetMapping("/api/v1/delivery-estimate")
    DeliveryEstimate estimate(@RequestParam @Min(100000) @Max(999999) int pincode) {
        boolean serviceable = pincode >= properties.firstPincode() && pincode <= properties.lastPincode();
        return new DeliveryEstimate(serviceable, properties.deliveryMinutes());
    }

    /** Null when stock cannot be read: products then show as available, and ordering checks again. */
    private Map<String, Integer> stock() {
        try {
            return backend.available();
        } catch (ApiException e) {
            log.atWarn().addKeyValue("code", e.code()).log("Stock is unavailable");
            return null;
        }
    }

    private static ProductView view(
            Product p, String name, String model, String displayWord, Map<String, Integer> stock) {
        boolean inStock = stock == null || stock.getOrDefault(p.id(), 0) > 0;
        return new ProductView(p.id(), p.id(), name, p.description(), p.pricePaise(), p.unit(), p.imageUrl(),
                p.theme(), model, displayWord, inStock, p.maxPerOrder());
    }
}
