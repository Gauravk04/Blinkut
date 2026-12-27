package com.blinkut.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.security.public-paths=/open"})
class PermissionTest {
    @SpringBootApplication
    @Import(Endpoints.class)
    static class App {}

    @RestController
    static class Endpoints {
        @RequiresPermission(Permission.ORDER_READ)
        @GetMapping("/for-users")
        String forUsers() {
            return "ok";
        }

        @RequiresPermission(Permission.PAYMENT_MANAGE)
        @GetMapping("/for-services")
        String forServices() {
            return "ok";
        }

        @PublicEndpoint
        @GetMapping("/open")
        String open() {
            return "ok";
        }

        @GetMapping("/undeclared")
        String undeclared() {
            return "ok";
        }
    }

    @LocalServerPort int port;
    @Autowired TokenService tokens;

    @Test
    void eachRoleReachesOnlyWhatItIsGranted() throws Exception {
        String user = tokens.issue("u1");
        String service = tokens.issueForService("checkout-service");

        assertThat(status("/for-users", user)).isEqualTo(200);
        assertThat(status("/for-users", service)).isEqualTo(403);
        assertThat(status("/for-services", service)).isEqualTo(200);
        assertThat(status("/for-services", user)).isEqualTo(403);
    }

    @Test
    void anEndpointWithoutADeclaredPermissionIsRefused() throws Exception {
        assertThat(status("/undeclared", tokens.issue("u1"))).isEqualTo(403);
    }

    @Test
    void onlyPublicEndpointsWorkWithoutAToken() throws Exception {
        assertThat(status("/open", null)).isEqualTo(200);
        assertThat(status("/for-users", null)).isEqualTo(401);
    }

    @Test
    void aRefusedRequestStillCarriesTheCallersCorrelationId() throws Exception {
        String id = UUID.randomUUID().toString();
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/for-users"))
                .header(CorrelationId.HEADER, id)
                .build();

        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.headers().firstValue(CorrelationId.HEADER)).hasValue(id);
        assertThat(response.body()).contains(id);
    }

    private int status(String path, String token) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient()
                .send(request.build(), HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }
}
