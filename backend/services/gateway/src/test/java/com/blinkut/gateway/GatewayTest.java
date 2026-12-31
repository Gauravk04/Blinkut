package com.blinkut.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.test.Concurrently;
import com.blinkut.common.test.RedisTestConfiguration;
import com.blinkut.common.web.CorrelationId;
import com.blinkut.common.web.TokenService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The gateway in front of one stand-in backend; checkout points at a port nobody listens on. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.gateway.requests-per-second=1",
        "blinkut.gateway.burst=5",
        "blinkut.gateway.max-concurrent-per-backend=2",
        "blinkut.gateway.checkout-url=http://localhost:1"})
@Import(RedisTestConfiguration.class)
class GatewayTest {
    private static final HttpServer BACKEND = startBackend();

    @DynamicPropertySource
    static void backends(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + BACKEND.getAddress().getPort();
        registry.add("blinkut.gateway.inventory-url", () -> url);
        registry.add("blinkut.gateway.catalog-url", () -> url);
        registry.add("blinkut.gateway.storefront-url", () -> url);
    }

    @AfterAll
    static void stopBackend() {
        BACKEND.stop(0);
    }

    @LocalServerPort int port;
    @Autowired TokenService tokens;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void forwardsBodyTokenAndCorrelationId() throws Exception {
        String token = token();
        String correlationId = UUID.randomUUID().toString();

        var response = http.send(request("/api/cart/reserve", token)
                        .header(CorrelationId.HEADER, correlationId)
                        .POST(HttpRequest.BodyPublishers.ofString("{\"qty\":1}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("Bearer " + token + "|" + correlationId + "|{\"qty\":1}");
        assertThat(response.headers().allValues(CorrelationId.HEADER)).containsExactly(correlationId);
    }

    @Test
    void forwardsTheWebsiteApiWithoutAToken() throws Exception {
        assertThat(get("/api/v1/products?collection=popular", null).statusCode()).isEqualTo(200);
    }

    @Test
    void refusesMissingTokensAndHidesInternalEndpoints() throws Exception {
        assertThat(get("/api/stores/s1/products", null).statusCode()).isEqualTo(401);
        assertThat(get("/internal/payments/1", token()).statusCode()).isEqualTo(403);
        assertThat(get("/internal/payments/1", tokens.issueForService("x")).statusCode()).isEqualTo(404);
    }

    @Test
    void showsTheWelcomePageWithoutAToken() throws Exception {
        var response = get("/", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("text/html"));
        assertThat(response.body()).contains("/api/eval/setup");
    }

    @Test
    void limitsEachUserSeparately() throws Exception {
        String busy = token();
        int refused = 0;
        String retryAfter = null;
        for (int i = 0; i < 10; i++) {
            var response = get("/api/stores/s1/products", busy);
            if (response.statusCode() == 429) {
                refused++;
                retryAfter = response.headers().firstValue("Retry-After").orElse(null);
            }
        }

        assertThat(refused).isBetween(1, 5);
        assertThat(retryAfter).isNotNull();
        assertThat(get("/api/stores/s1/products", token()).statusCode()).isEqualTo(200);
    }

    @Test
    void shedsLoadWhenABackendIsSlow() {
        var statuses = Concurrently.run(8, i -> () -> get("/api/stores/slow/products", token()).statusCode());

        assertThat(statuses).containsOnly(200, 429);
        assertThat(statuses).filteredOn(s -> s == 200).hasSizeLessThanOrEqualTo(4);
    }

    @Test
    void reportsAStoppedBackendAsUnavailable() throws Exception {
        var response = get("/api/orders/1", token());

        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.headers().firstValue("Retry-After")).isPresent();
    }

    private String token() {
        return tokens.issue("u-" + UUID.randomUUID());
    }

    private HttpRequest.Builder request(String path, String token) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }

    private HttpResponse<String> get(String path, String token) throws IOException, InterruptedException {
        return http.send(request(path, token).build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Echoes what it received; paths under "slow" take half a second. */
    private static HttpServer startBackend() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/", exchange -> {
                if (exchange.getRequestURI().getPath().contains("/slow/")) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                byte[] echo = (exchange.getRequestHeaders().getFirst("Authorization") + "|"
                        + exchange.getRequestHeaders().getFirst(CorrelationId.HEADER) + "|" + body)
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, echo.length);
                exchange.getResponseBody().write(echo);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
