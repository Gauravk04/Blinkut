package com.blinkut.ops;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.web.TokenService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The real service and SDK, with Prometheus, Loki and Gemini replaced by one stub server. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.ops.gemini.api-key=test-key",
        "blinkut.ops.gemini.models=busy-model,working-model"})
class AskApiTest {
    private static final String LOG_LINE = """
            {"@timestamp":"2026-01-31T14:33:00Z","log":{"level":"WARN"},"message":"Order will be retried",\
            "correlation_id":"c-1"}""";
    private static final List<String> MODEL_REQUESTS = new CopyOnWriteArrayList<>();
    private static final AtomicInteger MODEL_STATUS = new AtomicInteger(200);
    private static final AtomicInteger BUSY_MODEL_CALLS = new AtomicInteger();
    private static final HttpServer STUB = stub();

    @LocalServerPort int port;
    @Autowired JsonMapper json;
    @Autowired TokenService tokens;

    private final HttpClient http = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void stubAddresses(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + STUB.getAddress().getPort();
        registry.add("blinkut.ops.prometheus-url", () -> url);
        registry.add("blinkut.ops.loki-url", () -> url);
        registry.add("blinkut.ops.gemini.base-url", () -> url);
    }

    @AfterAll
    static void stop() {
        STUB.stop(0);
    }

    @BeforeEach
    void reset() {
        MODEL_REQUESTS.clear();
        MODEL_STATUS.set(200);
        BUSY_MODEL_CALLS.set(0);
    }

    @Test
    void answersFromTheEvidenceAndTheToolsTheModelAsksFor() throws Exception {
        var response = ask(tokens.issueForService("operator"));

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("answer").asString()).isEqualTo("Payments failed.");
        assertThat(body.path("model").asString()).isEqualTo("working-model");
        assertThat(BUSY_MODEL_CALLS).hasValue(1); // one attempt, then the next model
        assertThat(body.path("evidence")).extracting(entry -> entry.path("tool").asString())
                .containsExactly("incident_overview", "search_logs");
        assertThat(body.path("from").asString()).isEqualTo("2026-01-31T14:28:00Z");
        assertThat(body.path("to").asString()).isEqualTo("2026-01-31T14:38:00Z");
        assertThat(MODEL_REQUESTS).hasSize(2);
        assertThat(MODEL_REQUESTS.get(1)).contains("functionResponse", "Order will be retried");
    }

    @Test
    void stillReturnsTheEvidenceWhenTheModelIsDown() throws Exception {
        MODEL_STATUS.set(400);

        JsonNode body = json.readTree(ask(tokens.issueForService("operator")).body());

        assertThat(body.path("answer").isNull()).isTrue();
        assertThat(body.path("note").asString()).isNotEmpty();
        assertThat(body.path("evidence")).hasSize(1);
    }

    @Test
    void shoppersMayNeitherAskNorUseTheTools() throws Exception {
        String shopper = tokens.issue("u1");

        assertThat(ask(shopper).statusCode()).isEqualTo(403);
        assertThat(mcp(shopper).statusCode()).isEqualTo(403);
    }

    @Test
    void offersTheToolsOverMcp() throws Exception {
        var response = mcp(tokens.issueForService("operator"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("incident_overview", "query_metrics", "search_logs", "order_timeline");
    }

    private HttpResponse<String> ask(String token) throws IOException, InterruptedException {
        return post("/api/ops/ask", token, """
                {"question":"Why did checkout errors spike at 20:03?","at":"2026-01-31T20:03:00+05:30"}""");
    }

    private HttpResponse<String> mcp(String token) throws IOException, InterruptedException {
        return post("/internal/mcp", token, """
                {"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}""");
    }

    private HttpResponse<String> post(String path, String token, String body)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer stub() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/v1", exchange -> reply(exchange, 200, "{\"data\":{\"result\":[]}}"));
            server.createContext("/loki", exchange -> reply(exchange, 200,
                    "{\"data\":{\"result\":[{\"stream\":{\"service\":\"checkout-service\"},\"values\":[[\"1\","
                            + new JsonMapper().writeValueAsString(LOG_LINE) + "]]}]}}"));
            server.createContext("/v1beta/models/busy-model", exchange -> {
                BUSY_MODEL_CALLS.incrementAndGet();
                reply(exchange, 503, "{\"error\":{\"code\":503,\"message\":\"busy\"}}");
            });
            server.createContext("/v1beta", exchange -> {
                MODEL_REQUESTS.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String part = MODEL_REQUESTS.size() == 1
                        ? """
                          {"functionCall":{"name":"search_logs","args":{"level":"WARN",\
                          "from":"2026-01-31T20:00:00+05:30","to":"2026-01-31T20:05:00+05:30"}}}"""
                        : "{\"text\":\"Payments failed.\"}";
                reply(exchange, MODEL_STATUS.get(),
                        "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[" + part + "]}}]}");
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void reply(HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
