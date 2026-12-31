package com.blinkut.gateway;

import static org.springframework.cloud.gateway.server.mvc.filter.AfterFilterFunctions.removeResponseHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.path;

import com.blinkut.common.web.CorrelationId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

/** Only the public API is routed: /internal endpoints are not reachable through the gateway. */
@Configuration(proxyBeanMethods = false)
public class Routes {
    @Bean
    RouterFunction<ServerResponse> inventoryRoute(GatewaySettings settings, GatewayFilters filters) {
        return backend("inventory", path("/api/cart/**", "/api/eval/**"), settings.inventoryUrl(), filters);
    }

    @Bean
    RouterFunction<ServerResponse> checkoutRoute(GatewaySettings settings, GatewayFilters filters) {
        return backend("checkout", path("/api/checkout", "/api/orders/**", "/api/payments/**"),
                settings.checkoutUrl(), filters);
    }

    @Bean
    RouterFunction<ServerResponse> catalogRoute(GatewaySettings settings, GatewayFilters filters) {
        return backend("catalog", path("/api/stores/**"), settings.catalogUrl(), filters);
    }

    /** The website's API, under its own version prefix. */
    @Bean
    RouterFunction<ServerResponse> storefrontRoute(GatewaySettings settings, GatewayFilters filters) {
        return backend("storefront", path("/api/v1/**"), settings.storefrontUrl(), filters);
    }

    private static RouterFunction<ServerResponse> backend(
            String name, RequestPredicate paths, String url, GatewayFilters filters) {
        return route(name)
                .route(paths, http())
                .before(uri(url))
                .before(filters.correlationId())
                .filter(filters.rateLimit())
                .filter(filters.bulkhead(name))
                .after(removeResponseHeader(CorrelationId.HEADER)) // the gateway has set it already
                .build();
    }
}
