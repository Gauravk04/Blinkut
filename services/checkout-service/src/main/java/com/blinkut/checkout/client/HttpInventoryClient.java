package com.blinkut.checkout.client;

import com.blinkut.checkout.domain.CheckoutProperties;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.ServiceClients;
import com.blinkut.common.web.TokenService;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
class HttpInventoryClient implements InventoryClient {
    private record HoldRequest(String userId, long seconds) {}

    private record ConfirmResponse(boolean confirmed) {}

    private final RestClient http;
    private final TokenService tokens;

    HttpInventoryClient(ServiceClients clients, TokenService tokens, CheckoutProperties properties) {
        this.http = clients.create(properties.inventoryUrl(), properties.callTimeout());
        this.tokens = tokens;
    }

    @Override
    public Hold hold(UUID id, String userId, Duration atLeast) {
        try {
            return post(id, "hold").body(new HoldRequest(userId, atLeast.toSeconds()))
                    .retrieve().body(Hold.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        } catch (HttpClientErrorException.Conflict e) {
            throw new ApiException(ErrorCode.INVALID_STATE);
        } catch (RestClientException e) {
            throw new ApiException(ErrorCode.UNAVAILABLE, Duration.ofSeconds(2));
        }
    }

    @Override
    public boolean confirm(UUID id) {
        try {
            return post(id, "confirm").retrieve().body(ConfirmResponse.class).confirmed();
        } catch (HttpClientErrorException.NotFound e) {
            return false;
        }
    }

    @Override
    public void release(UUID id) {
        try {
            post(id, "release").retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // nothing is held, which is what we wanted
        }
    }

    private RestClient.RequestBodySpec post(UUID id, String action) {
        return http.post()
                .uri("/internal/reservations/{id}/{action}", id, action)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issueForService("checkout-service"));
    }
}
