package com.blinkut.common.events;

import java.util.Arrays;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration(afterName = {
        "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
        "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration",
        "org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration"})
@EnableConfigurationProperties(EventsProperties.class)
@EnableScheduling
public class EventsAutoConfiguration {
    @Bean
    OutboxPublisher outboxPublisher(JdbcClient jdbc, JsonMapper json) {
        return new OutboxPublisher(jdbc, json);
    }

    @Bean
    EventReader eventReader(JsonMapper json) {
        return new EventReader(json);
    }

    @Bean
    ProcessedEvents processedEvents(JdbcClient jdbc, PlatformTransactionManager transactionManager) {
        return new ProcessedEvents(jdbc, transactionManager);
    }

    @Bean
    @ConditionalOnBooleanProperty(name = "blinkut.outbox.relay.enabled", matchIfMissing = true)
    OutboxRelay outboxRelay(JdbcClient jdbc, KafkaTemplate<String, String> kafka,
            PlatformTransactionManager transactionManager, EventsProperties properties) {
        return new OutboxRelay(jdbc, kafka, transactionManager, properties.relayBatchSize());
    }

    /** Retries in place (keeping order), then moves the message to "<topic>.dlq". */
    @Bean
    CommonErrorHandler eventErrorHandler(KafkaTemplate<String, String> kafka, EventsProperties properties) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, error) -> new TopicPartition(Topic.deadLetterName(record.topic()), -1));
        var handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(properties.retryDelayMillis(), properties.retries()));
        handler.addNotRetryableExceptions(InvalidEventException.class);
        return handler;
    }

    @Bean
    KafkaAdmin.NewTopics eventTopics(EventsProperties properties) {
        return new KafkaAdmin.NewTopics(Arrays.stream(Topic.values())
                .flatMap(topic -> Stream.of(topic.topicName(), Topic.deadLetterName(topic.topicName())))
                .map(name -> TopicBuilder.name(name)
                        .partitions(properties.partitions())
                        .replicas(properties.replicas())
                        .build())
                .toArray(NewTopic[]::new));
    }
}
