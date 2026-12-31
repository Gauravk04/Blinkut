package com.blinkut.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedisTestConfiguration;
import com.blinkut.common.web.TokenService;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.eval.enabled=true"})
@Import({PostgresTestConfiguration.class, RedisTestConfiguration.class})
class NearestStoreTest {
    private static final String HERE = ",\"location\":{\"latitude\":28.60,\"longitude\":77.20}";

    @LocalServerPort int port;
    @Autowired JsonMapper json;
    @Autowired TokenService tokens;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void offersTheNearestStoreWithStockOnlyToAShopperWhoSendsALocation() throws Exception {
        // Nearest first: the chosen store is empty, so is the closest other one, and the last is too far.
        stock("near-chosen", "milk", 0, 28.60, 77.20);
        stock("near-empty", "milk", 0, 28.601, 77.20);
        stock("near-second", "milk", 5, 28.65, 77.20);
        stock("near-third", "milk", 5, 28.70, 77.20);
        stock("near-far", "milk", 5, 19.07, 72.87);
        String shopper = tokens.issue("shopper");

        assertThat(reserve("near-chosen", "milk", "", shopper).statusCode()).isEqualTo(409);

        var response = reserve("near-chosen", "milk", HERE, shopper);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.readTree(response.body()).get("store_id").asString()).isEqualTo("near-second");
    }

    @Test
    void staysSoldOutWhenNoStoreInReachHasStock() throws Exception {
        stock("lone-chosen", "eggs", 0, -10, 10);
        stock("lone-far", "eggs", 5, 10, -10);

        var response = reserve("lone-chosen", "eggs", ",\"location\":{\"latitude\":-10,\"longitude\":10}",
                tokens.issue("shopper"));

        assertThat(response.statusCode()).isEqualTo(409);
    }

    @Test
    void rejectsAnImpossibleLocationAndAShopperMovingAStore() throws Exception {
        stock("bad-chosen", "bread", 1, 0, 0);
        String shopper = tokens.issue("shopper");

        var impossible = ",\"location\":{\"latitude\":91,\"longitude\":0}";
        assertThat(reserve("bad-chosen", "bread", impossible, shopper).statusCode()).isEqualTo(400);
        assertThat(locate("bad-chosen", 0, 0, shopper).statusCode()).isEqualTo(403);
    }

    /** Each scenario uses its own product, so their stores never see each other. */
    private void stock(String store, String product, int units, double latitude, double longitude)
            throws Exception {
        var setup = send("POST", "/api/eval/setup", "{\"store_id\":\"" + store + "\",\"product_id\":\""
                + product + "\",\"stock\":" + units + ",\"users\":0}", null);
        assertThat(setup.statusCode()).isEqualTo(200);
        assertThat(locate(store, latitude, longitude, tokens.issueForService("tool")).statusCode())
                .isEqualTo(204);
    }

    private HttpResponse<String> locate(String store, double latitude, double longitude, String token)
            throws IOException, InterruptedException {
        return send("PUT", "/internal/stores/" + store + "/location",
                "{\"latitude\":" + latitude + ",\"longitude\":" + longitude + "}", token);
    }

    private HttpResponse<String> reserve(String store, String product, String location, String token)
            throws IOException, InterruptedException {
        return send("POST", "/api/cart/reserve", "{\"store_id\":\"" + store + "\",\"product_id\":\""
                + product + "\",\"qty\":1" + location + "}", token);
    }

    private HttpResponse<String> send(String method, String path, String body, String token)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
