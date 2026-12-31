package com.blinkut.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.events.EventEnvelope;
import com.blinkut.contracts.inventory.InventoryEventType;
import com.blinkut.contracts.inventory.StockChanged;
import com.blinkut.contracts.order.OrderChanged;
import com.blinkut.contracts.order.OrderEventType;
import com.blinkut.contracts.payment.PaymentEventType;
import com.blinkut.contracts.payment.PaymentWebhook;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/** Fails when a schema file and the Java types it documents drift apart. */
class SchemaTest {
    private final JsonMapper json = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .build();

    @Test
    void envelopeMatches() {
        matchesFields("envelope", new EventEnvelope<>(null, null, 1, null, null, null, null));
    }

    @Test
    void payloadsAndEventTypesMatch() {
        matchesFields("inventory", new StockChanged(null, null, null, null, 0, 0, 0));
        matchesFields("order", new OrderChanged(null, null, null, null, null, 0, 0, null));
        matchesFields("payment", new PaymentWebhook(null, null, null, null));
        matchesTypes("inventory", InventoryEventType.values());
        matchesTypes("order", OrderEventType.values());
        matchesTypes("payment", PaymentEventType.values());
    }

    private void matchesFields(String schema, Object sample) {
        assertThat(load(schema).get("properties").propertyNames())
                .containsExactlyInAnyOrderElementsOf(json.valueToTree(sample).propertyNames());
    }

    private void matchesTypes(String schema, Enum<?>[] types) {
        assertThat(load(schema).get("x-event-types").valueStream().map(JsonNode::asString))
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(types).map(Enum::name).toList());
    }

    private JsonNode load(String schema) {
        return json.readTree(Path.of("..", "schemas", schema + ".schema.json").toFile());
    }
}
