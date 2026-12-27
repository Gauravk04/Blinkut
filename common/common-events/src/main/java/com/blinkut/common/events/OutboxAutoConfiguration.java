package com.blinkut.common.events;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/** Database side of the framework, only for services that have one. */
@AutoConfiguration(
        after = EventsAutoConfiguration.class,
        afterName = "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration")
@ConditionalOnBean(JdbcClient.class)
public class OutboxAutoConfiguration {
    @Bean
    OutboxPublisher outboxPublisher(JdbcClient jdbc, JsonMapper json) {
        return new OutboxPublisher(jdbc, json);
    }

    @Bean
    OutboxMetrics outboxMetrics(JdbcClient jdbc) {
        return new OutboxMetrics(jdbc);
    }

    @Bean
    ProcessedEvents processedEvents(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        return new ProcessedEvents(jdbc, transactionManager);
    }

    @Bean
    @ConditionalOnBooleanProperty(name = "blinkut.outbox.relay.enabled", matchIfMissing = true)
    OutboxRelay outboxRelay(JdbcClient jdbc, KafkaTemplate<String, String> kafka,
            PlatformTransactionManager transactionManager, EventsProperties properties) {
        return new OutboxRelay(jdbc, kafka, transactionManager, properties.relayBatchSize(),
                properties.relayMaxBatches());
    }
}
