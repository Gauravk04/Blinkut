package com.blinkut.catalog;

import com.blinkut.common.events.EventConsumer;
import com.blinkut.common.events.EventEnvelope;
import com.blinkut.common.events.EventReader;
import com.blinkut.common.events.Topic;
import com.blinkut.contracts.inventory.InventoryEventType;
import com.blinkut.contracts.inventory.StockChanged;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.ConsumerSeekAware;
import org.springframework.stereotype.Component;

/** Builds the read model from inventory events, and can rebuild it by reading them again. */
@Component
public class InventoryProjection extends EventConsumer<InventoryEventType, StockChanged>
        implements ConsumerSeekAware {
    private final CatalogReadModel readModel;
    private final CatalogCache cache;
    private final ThreadLocal<ConsumerSeekCallback> threadCallback = new ThreadLocal<>();
    private final Map<TopicPartition, ConsumerSeekCallback> assigned = new ConcurrentHashMap<>();

    InventoryProjection(EventReader reader, CatalogReadModel readModel, CatalogCache cache) {
        super(reader, InventoryEventType.class, StockChanged.class);
        this.readModel = readModel;
        this.cache = cache;
    }

    @KafkaListener(topics = Topic.Names.INVENTORY_EVENTS, groupId = "catalog-service",
            concurrency = "${blinkut.catalog.consumers:4}")
    void on(String message) {
        consume(message);
    }

    @Override
    protected void process(EventEnvelope<InventoryEventType, StockChanged> event) {
        // Every inventory event carries the full current level.
        if (readModel.apply(event.payload())) {
            cache.refresh(event.payload().storeId());
        }
    }

    /** Rereads this instance's partitions from the start; returns how many there are. */
    public int replay() {
        assigned.forEach((partition, callback) ->
                callback.seekToBeginning(partition.topic(), partition.partition()));
        return assigned.size();
    }

    @Override
    public void registerSeekCallback(ConsumerSeekCallback callback) {
        threadCallback.set(callback);
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        assignments.keySet().forEach(partition -> assigned.put(partition, threadCallback.get()));
    }

    @Override
    public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
        partitions.forEach(assigned::remove);
    }
}
