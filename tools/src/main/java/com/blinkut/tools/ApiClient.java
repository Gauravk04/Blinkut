package com.blinkut.tools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JSON over HTTP, waiting and trying again whenever the server says it is too busy. */
public class ApiClient implements AutoCloseable {
    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);

    /** A response with its JSON body. */
    public record Response(int status, JsonNode body) {
        /** The body of a successful response; fails on any other status. */
        JsonNode expect(HttpStatus expected) {
            Checks.require(status == expected.value(), () -> status + " " + body);
            return body;
        }
    }

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final JsonMapper json = JsonMapper.builder().build();

    Response get(String url, Map<String, String> headers) {
        return send(HttpMethod.GET, url, null, headers, DEFAULT_TIMEOUT);
    }

    Response post(String url, Object body, Map<String, String> headers) {
        return send(HttpMethod.POST, url, body, headers, DEFAULT_TIMEOUT);
    }

    Response send(HttpMethod method, String url, Object body, Map<String, String> headers, Duration timeout) {
        var builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .method(method.name(), body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        headers.forEach(builder::header);
        var request = builder.build();
        try {
            while (true) {
                var response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != HttpStatus.TOO_MANY_REQUESTS.value()) {
                    return new Response(response.statusCode(), json.readTree(response.body()));
                }
                var wait = response.headers().firstValueAsLong(HttpHeaders.RETRY_AFTER).orElseThrow();
                Checks.sleep(Duration.ofSeconds(wait));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(method + " " + url + " failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(method + " " + url + " interrupted", e);
        }
    }

    String pretty(JsonNode node) {
        return json.writerWithDefaultPrettyPrinter().writeValueAsString(node);
    }

    JsonNode parse(String text) {
        return json.readTree(text);
    }

    static Map<String, String> bearer(String token) {
        return Map.of(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    @Override
    public void close() {
        http.close();
    }
}
