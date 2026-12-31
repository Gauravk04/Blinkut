package com.blinkut.common.events;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;

/**
 * Reads a topic's dead-letter queue and sends messages back to the topic. A message stays pending
 * until it is replayed; one that fails again returns to the queue. Replay is at least once, so
 * consumers must tolerate repeats.
 */
public class DeadLetters {
    private static final String REPLAY_GROUP = "dead-letter-replay";
    private static final Duration POLL = Duration.ofMillis(500);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);

    /** A message that could not be handled, with the group that gave up and why. */
    public record DeadLetter(int partition, long offset, String key, String failedGroup, String error,
            String body) {}

    private record Message(String key, String body) {}

    private final ConsumerFactory<String, String> consumers;
    private final KafkaTemplate<String, String> kafka;
    private final Set<Topic> topics;

    public DeadLetters(ConsumerFactory<String, String> consumers, KafkaTemplate<String, String> kafka,
            List<Topic> topics) {
        this.consumers = consumers;
        this.kafka = kafka;
        this.topics = Set.copyOf(topics);
    }

    /** The oldest messages not yet replayed. */
    public List<DeadLetter> pending(Topic topic, int limit) {
        return read(topic, limit, (consumer, records) -> records.stream().map(DeadLetters::describe).toList());
    }

    /**
     * Sends the oldest pending messages back to their topic; returns how many were sent. Each group
     * that gave up on a message left its own copy, but sending it once reaches them all, so
     * identical copies are sent once.
     */
    public synchronized int replay(Topic topic, int limit) {
        return read(topic, limit, (consumer, records) -> {
            var messages = records.stream().map(r -> new Message(r.key(), r.value())).distinct().toList();
            send(topic, messages);
            var next = new HashMap<TopicPartition, OffsetAndMetadata>();
            records.forEach(r -> next.put(new TopicPartition(r.topic(), r.partition()),
                    new OffsetAndMetadata(r.offset() + 1)));
            consumer.commitSync(next);
            return messages.size();
        });
    }

    private <R> R read(Topic topic, int limit,
            BiFunction<Consumer<String, String>, List<ConsumerRecord<String, String>>, R> action) {
        if (!topics.contains(topic)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        String name = Topic.deadLetterName(topic.topicName());
        // Without this, closing the consumer after only listing would mark the messages as replayed.
        var manualCommit = new Properties();
        manualCommit.setProperty(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, Boolean.FALSE.toString());
        try (Consumer<String, String> consumer = consumers.createConsumer(REPLAY_GROUP, null, null, manualCommit)) {
            var partitions = consumer.partitionsFor(name).stream()
                    .map(p -> new TopicPartition(name, p.partition()))
                    .collect(Collectors.toSet());
            consumer.assign(partitions);
            var ends = consumer.endOffsets(partitions);
            var starts = consumer.beginningOffsets(partitions);
            var committed = consumer.committed(partitions);
            partitions.forEach(p -> {
                OffsetAndMetadata done = committed.get(p);
                consumer.seek(p, done == null ? starts.get(p) : Math.max(done.offset(), starts.get(p)));
            });
            var records = new ArrayList<ConsumerRecord<String, String>>();
            long deadline = System.nanoTime() + READ_TIMEOUT.toNanos();
            // Stops at the end seen on entry, so a message that fails again is not read twice.
            while (records.size() < limit && System.nanoTime() < deadline
                    && partitions.stream().anyMatch(p -> consumer.position(p) < ends.get(p))) {
                for (var record : consumer.poll(POLL)) {
                    var partition = new TopicPartition(record.topic(), record.partition());
                    if (records.size() < limit && record.offset() < ends.get(partition)) {
                        records.add(record);
                    }
                }
            }
            return action.apply(consumer, records);
        }
    }

    private void send(Topic topic, List<Message> messages) {
        var sends = messages.stream().map(m -> kafka.send(topic.topicName(), m.key(), m.body())).toList();
        try {
            for (var send : sends) {
                send.get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.UNAVAILABLE);
        } catch (ExecutionException | TimeoutException e) {
            throw new ApiException(ErrorCode.UNAVAILABLE);
        }
    }

    private static DeadLetter describe(ConsumerRecord<String, String> record) {
        String cause = header(record, KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN);
        // The exception's type only: its message could quote personal data.
        return new DeadLetter(record.partition(), record.offset(), record.key(),
                header(record, KafkaHeaders.DLT_ORIGINAL_CONSUMER_GROUP),
                cause != null ? cause : header(record, KafkaHeaders.DLT_EXCEPTION_FQCN),
                record.value());
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        var header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
