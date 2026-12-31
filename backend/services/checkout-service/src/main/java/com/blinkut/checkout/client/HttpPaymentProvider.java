package com.blinkut.checkout.client;

import com.blinkut.checkout.domain.CheckoutProperties;
import com.blinkut.common.web.ServiceClients;
import com.blinkut.common.web.TokenService;
import com.blinkut.contracts.payment.PaymentState;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class HttpPaymentProvider implements PaymentProvider {
    private record ChargeRequest(UUID orderId, long amount) {}

    private record StateResponse(PaymentState state) {}

    private final RestClient http;
    private final TokenService tokens;

    HttpPaymentProvider(ServiceClients clients, TokenService tokens, CheckoutProperties properties) {
        this.http = clients.create(properties.paymentUrl(), properties.callTimeout());
        this.tokens = tokens;
    }

    @Override
    public void charge(UUID orderId, long amount) {
        http.post().uri("/internal/payments").header(HttpHeaders.AUTHORIZATION, bearer())
                .body(new ChargeRequest(orderId, amount))
                .retrieve().toBodilessEntity();
    }

    @Override
    public PaymentState state(UUID orderId) {
        return http.get().uri("/internal/payments/{id}", orderId).header(HttpHeaders.AUTHORIZATION, bearer())
                .retrieve().body(StateResponse.class).state();
    }

    @Override
    public void refund(UUID orderId) {
        http.post().uri("/internal/payments/{id}/refund", orderId).header(HttpHeaders.AUTHORIZATION, bearer())
                .retrieve().toBodilessEntity();
    }

    private String bearer() {
        return "Bearer " + tokens.issueForService("checkout-service");
    }
}
