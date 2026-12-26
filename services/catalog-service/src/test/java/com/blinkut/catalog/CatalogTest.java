package com.blinkut.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.events.EventEnvelope;
import com.blinkut.common.events.Topic;
import com.blinkut.common.test.RedisTestConfiguration;
import com.blinkut.common.test.RedpandaTestConfiguration;
import com.blinkut.common.web.TokenService;
import com.blinkut.contracts.inventory.InventoryEventType;
import com.blinkut.contracts.inventory.StockChanged;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long")
@Import({RedisTestConfiguration.class, RedpandaTestConfiguration.class})
class CatalogTest {
    @LocalServerPort int port;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired JsonMapper json;
    @Autowired TokenService tokens;
    @Autowired CatalogReadModel readModel;
    @Autowired InventoryProjection projection;
    @Autowired StringRedisTemplate redis;

    @Test
    void showsTheNewestLevelWhateverTheDeliveryOrder() throws Exception {
        publish("s1", "milk", 5, 2);
        publish("s1", "milk", 9, 1); // older: ignored
        publish("s1", "bread", 3, 1);

        var expected = List.of(
                new CatalogReadModel.ProductStock("bread", 3), new CatalogReadModel.ProductStock("milk", 5));
        await(() -> readModel.products("s1").equals(expected));

        var response = get("/api/stores/s1/products", tokens.issue("u1"));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"store_id\":\"s1\",\"products\":["
                + "{\"product_id\":\"bread\",\"available\":3},{\"product_id\":\"milk\",\"available\":5}]}");
    }

    @Test
    void replayRebuildsALostReadModel() throws Exception {
        publish("s2", "eggs", 7, 1);
        publish("s2", "eggs", 6, 2);
        var expected = List.of(new CatalogReadModel.ProductStock("eggs", 6));
        await(() -> readModel.products("s2").equals(expected));
        redis.delete(List.of(CatalogReadModel.availableKey("s2"), CatalogReadModel.versionKey("s2")));
        assertThat(readModel.products("s2")).isEmpty();

        assertThat(projection.replay()).isPositive();

        await(() -> readModel.products("s2").equals(expected));
    }

    @Test
    void needsATokenAndReplayNeedsAServiceToken() throws Exception {
        assertThat(get("/api/stores/s1/products", null).statusCode()).isEqualTo(401);
        var replay = request("/internal/catalog/replay", tokens.issue("u1"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        assertThat(HttpClient.newHttpClient().send(replay, HttpResponse.BodyHandlers.ofString()).statusCode())
                .isEqualTo(403);
    }

    private void publish(String store, String product, int available, long version) {
        var change = new StockChanged(store, product, null, null, 1, available, version);
        var event = new EventEnvelope<>(UUID.randomUUID(), InventoryEventType.STOCK_RESERVED, 1, Instant.now(),
                UUID.randomUUID().toString(), product, change);
        kafka.send(Topic.INVENTORY_EVENTS.topicName(), product, json.writeValueAsString(event));
    }

    private HttpResponse<String> get(String path, String token) throws IOException, InterruptedException {
        return HttpClient.newHttpClient()
                .send(request(path, token).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path, String token) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("timed out").isLessThan(deadline);
            Thread.sleep(50);
        }
    }
}
