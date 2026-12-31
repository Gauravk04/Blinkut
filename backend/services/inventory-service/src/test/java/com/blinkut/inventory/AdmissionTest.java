package com.blinkut.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedisTestConfiguration;
import com.blinkut.common.web.TokenService;
import com.blinkut.inventory.domain.ReservationService;
import com.blinkut.inventory.domain.StockKey;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.admission.admissions-per-second=2",
        "blinkut.admission.sold-out-ttl=1m"})
@Import({PostgresTestConfiguration.class, RedisTestConfiguration.class})
class AdmissionTest {
    @LocalServerPort int port;
    @Autowired TokenService tokens;
    @Autowired ReservationService service;
    @Autowired JsonMapper json;

    @Test
    void queuesArrivalsBeyondTheRateAndAdmitsThemInTurn() throws Exception {
        var stock = seeded(100);
        var users = new ArrayList<String>();
        var statuses = new ArrayList<Integer>();
        HttpResponse<String> queued = null;
        for (int i = 0; i < 4; i++) {
            users.add(tokens.issue("q-" + UUID.randomUUID()));
            var response = reserve(stock, users.get(i));
            statuses.add(response.statusCode());
            if (i == 3) {
                queued = response;
            }
        }

        assertThat(statuses).startsWith(200, 200).endsWith(429);
        assertThat(queued.headers().firstValue("Retry-After")).isPresent();
        assertThat(queued.headers().firstValue("X-Queue-Position")).isPresent();

        Thread.sleep(2_000);
        assertThat(reserve(stock, users.get(3)).statusCode()).isEqualTo(200);
    }

    @Test
    void releasedStockCanBeSoldAtOnceDespiteTheSoldOutMarker() throws Exception {
        var stock = seeded(1);
        var first = reserve(stock, tokens.issue("a-" + UUID.randomUUID()));
        String id = json.readTree(first.body()).get("reservation_id").asString();

        assertThat(reserve(stock, tokens.issue("b")).statusCode()).isEqualTo(409); // sets the marker
        Thread.sleep(1_100);
        assertThat(reserve(stock, tokens.issue("c")).statusCode()).isEqualTo(409); // answered by it

        service.release(UUID.fromString(id));
        Thread.sleep(1_100);

        assertThat(reserve(stock, tokens.issue("d")).statusCode()).isEqualTo(200);
    }

    private StockKey seeded(int quantity) {
        var key = new StockKey("store-1", "product-" + UUID.randomUUID());
        service.seed(key, quantity);
        return key;
    }

    private HttpResponse<String> reserve(StockKey stock, String token)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/cart/reserve"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"store_id\":\"" + stock.storeId()
                        + "\",\"product_id\":\"" + stock.productId() + "\",\"qty\":1}"))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }
}
