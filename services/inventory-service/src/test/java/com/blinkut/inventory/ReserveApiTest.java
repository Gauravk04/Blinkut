package com.blinkut.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.test.Concurrently;
import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedisTestConfiguration;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Drives the service over HTTP the way the automated evaluation does. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.eval.enabled=true"})
@Import({PostgresTestConfiguration.class, RedisTestConfiguration.class})
class ReserveApiTest {
    private static final String RESERVE = "{\"store_id\":\"s1\",\"product_id\":\"hot\",\"qty\":1}";

    @LocalServerPort int port;
    @Autowired JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void seedsThenSellsExactlyTheStock() throws Exception {
        var setup = post("/api/eval/setup",
                "{\"store_id\":\"s1\",\"product_id\":\"hot\",\"stock\":10,\"users\":50}", null);
        assertThat(setup.statusCode()).isEqualTo(200);
        JsonNode users = json.readTree(setup.body()).get("users");
        assertThat(users.size()).isEqualTo(50);

        var responses = Concurrently.run(50,
                i -> () -> post("/api/cart/reserve", RESERVE, users.get(i).get("token").asString()));

        assertThat(responses).filteredOn(r -> r.statusCode() == 200).hasSize(10)
                .allSatisfy(r -> assertThat(json.readTree(r.body()).get("reservation_id")).isNotNull());
        assertThat(responses).filteredOn(r -> r.statusCode() == 409).hasSize(40);
    }

    @Test
    void reserveNeedsAToken() throws Exception {
        var response = post("/api/cart/reserve", RESERVE, null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(json.readTree(response.body()).get("code").asString()).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void invalidRequestIsRejected() throws Exception {
        var setup = post("/api/eval/setup",
                "{\"store_id\":\"s2\",\"product_id\":\"p\",\"stock\":1,\"users\":1}", null);
        String token = json.readTree(setup.body()).get("users").get(0).get("token").asString();

        var response = post("/api/cart/reserve", "{\"store_id\":\"s2\",\"product_id\":\"p\",\"qty\":0}", token);

        assertThat(response.statusCode()).isEqualTo(400);
    }

    private HttpResponse<String> post(String path, String body, String token)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
