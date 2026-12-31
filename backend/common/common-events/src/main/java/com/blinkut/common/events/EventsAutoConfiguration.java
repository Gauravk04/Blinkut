package com.blinkut.common.events;

import java.util.Arrays;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.task.ThreadPoolTaskSchedulerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

/** Broker side of the framework; needs no database. */
@AutoConfiguration(
        afterName = {
                "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration",
                "org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration",
                // Our scheduler is also an executor, so it must not hide Boot's task executor.
                "org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration"},
        beforeName = "org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration")
@EnableConfigurationProperties(EventsProperties.class)
@EnableScheduling
public class EventsAutoConfiguration {
    /**
     * With virtual threads, Boot's own scheduler runs every fixed-delay job on one thread, so a slow
     * job would hold up all the others.
     */
    @Bean
    @ConditionalOnMissingBean(TaskScheduler.class)
    ThreadPoolTaskScheduler taskScheduler(ThreadPoolTaskSchedulerBuilder builder, EventsProperties properties) {
        return builder.poolSize(properties.schedulerThreads()).build();
    }

    @Bean
    EventReader eventReader(JsonMapper json) {
        return new EventReader(json);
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

    /** Present only in a service that names the topics whose dead letters it manages. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty("blinkut.events.dead-letter-topics")
    @Import(DeadLetterController.class)
    static class DeadLetterConfiguration {
        @Bean
        DeadLetters deadLetters(ConsumerFactory<String, String> consumers, KafkaTemplate<String, String> kafka,
                EventsProperties properties) {
            return new DeadLetters(consumers, kafka, properties.deadLetterTopics());
        }
    }

    @Bean
    KafkaAdmin.NewTopics eventTopics(EventsProperties properties) {
        return new KafkaAdmin.NewTopics(Arrays.stream(Topic.values())
                .flatMap(topic -> Stream.of(topic.topicName(), Topic.deadLetterName(topic.topicName())))
                .map(name -> TopicBuilder.name(name)
                        .partitions(properties.partitions())
                        .replicas(properties.replicas())
                        .config(TopicConfig.RETENTION_MS_CONFIG, Long.toString(properties.retentionMillis()))
                        .build())
                .toArray(NewTopic[]::new));
    }
}
