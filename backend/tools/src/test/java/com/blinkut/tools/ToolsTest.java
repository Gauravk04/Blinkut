package com.blinkut.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.blinkut.common.test.CodingRules;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class ToolsTest {
    private static final String SECRET = "test-secret-of-at-least-32-bytes!!";

    @TempDir
    Path directory;

    @Test
    void usesNoStringMatching() {
        CodingRules.assertNoStringMatching("com.blinkut.tools");
    }

    @Test
    void readsCommandWords() {
        assertThat(Command.parse(Command.class, "dead-letters")).isEqualTo(Command.DEAD_LETTERS);
        assertThatThrownBy(() -> Command.parse(Command.class, "drop")).isInstanceOf(UsageException.class);
    }

    @Test
    void signsServiceTokensWithTheSecretFromTheConfigFile() throws IOException {
        var config = Files.writeString(directory.resolve("local.yml"),
                "blinkut:\n  security:\n    jwt-secret: " + SECRET + "\n");

        var token = ServiceTokens.load(Map.of(), config).issueForService("replay-tool");

        var claims = decode(token, SECRET);
        assertThat(claims.getSubject()).isEqualTo("replay-tool");
        assertThat(claims.getClaimAsStringList("roles")).containsExactly("SERVICE");
    }

    @Test
    void theEnvironmentOverridesTheConfigFile() throws IOException {
        var config = Files.writeString(directory.resolve("local.yml"),
                "blinkut:\n  security:\n    jwt-secret: another-secret-of-at-least-32-bytes\n");

        var token = ServiceTokens.load(Map.of("JWT_SECRET", SECRET), config).issueForService("ask-tool");

        assertThat(decode(token, SECRET).getSubject()).isEqualTo("ask-tool");
    }

    @Test
    void failsWithoutASecret() {
        assertThatThrownBy(() -> ServiceTokens.load(Map.of(), directory.resolve("missing.yml")))
                .isInstanceOf(AssertionError.class);
    }

    @Test
    void waitsAndRetriesWhenTheServerIsBusy() throws IOException {
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            boolean isBusy = calls.incrementAndGet() == 1;
            if (isBusy) {
                exchange.getResponseHeaders().add("Retry-After", "0");
            }
            var body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(isBusy ? 429 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try (var api = new ApiClient()) {
            var response = api.get("http://localhost:" + server.getAddress().getPort() + "/", Map.of());

            assertThat(response.status()).isEqualTo(200);
            assertThat(calls).hasValue(2);
        } finally {
            server.stop(0);
        }
    }

    private static Jwt decode(String token, String secret) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return NimbusJwtDecoder.withSecretKey(key).build().decode(token);
    }
}
