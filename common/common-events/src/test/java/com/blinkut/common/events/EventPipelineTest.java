package com.blinkut.common.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedpandaTestConfiguration;
import com.blinkut.common.web.ApiException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Outbox, relay, broker, idempotent consumer and dead-letter queue, end to end. */
@SpringBootTest(properties = {
        "blinkut.events.dead-letter-topics=ORDER_EVENTS",
        "spring.threads.virtual.enabled=true",
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long"})
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class})
class EventPipelineTest {
    enum TestEventType implements EventType { NOTED }

    record Note(int number, boolean poison) {}

    static class NoteConsumer extends IdempotentConsumer<TestEventType, Note> {
        final List<Integer> handled = new CopyOnWriteArrayList<>();
        final List<String> messages = new CopyOnWriteArrayList<>();
        final List<String> deadLetters = new CopyOnWriteArrayList<>();
        volatile boolean broken = true;

        NoteConsumer(EventReader reader, ProcessedEvents processed) {
            super(reader, processed, "notes", TestEventType.class, Note.class);
        }

        @KafkaListener(topics = Topic.Names.ORDER_EVENTS, groupId = "notes")
        void on(String message) {
            messages.add(message);
            consume(message);
        }

        @KafkaListener(topics = Topic.Names.ORDER_EVENTS + ".dlq", groupId = "notes-dlq")
        void onDeadLetter(String message) {
            deadLetters.add(message);
        }

        @Override
        protected void handle(EventEnvelope<TestEventType, Note> event) {
            if (event.payload().poison() && broken) {
                throw new IllegalStateException("cannot handle");
            }
            handled.add(event.payload().number());
        }
    }

    @SpringBootApplication
    static class App {
        @Bean
        NoteConsumer noteConsumer(EventReader reader, ProcessedEvents processed) {
            return new NoteConsumer(reader, processed);
        }
    }

    @Autowired OutboxPublisher publisher;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired NoteConsumer consumer;
    @Autowired OutboxMetrics metrics;
    @Autowired DeadLetters deadLetters;
    @Autowired TaskScheduler scheduler;

    @Test
    void aBlockedFixedDelayJobDoesNotHoldUpAnother() throws InterruptedException {
        var release = new CountDownLatch(1);
        var blocked = new CountDownLatch(1);
        var other = new CountDownLatch(1);
        var slow = scheduler.scheduleWithFixedDelay(() -> {
            blocked.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, Duration.ofMillis(10));
        assertThat(blocked.await(5, TimeUnit.SECONDS)).isTrue();

        var quick = scheduler.scheduleWithFixedDelay(other::countDown, Duration.ofMillis(10));

        try {
            assertThat(other.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            slow.cancel(true);
            quick.cancel(false);
            release.countDown();
        }
    }

    @Test
    void deliversInOrderOnceAndDeadLettersWhatFails() throws Exception {
        var transaction = new TransactionTemplate(transactionManager);
        for (int i = 1; i <= 20; i++) {
            var note = new Note(i, false);
            transaction.executeWithoutResult(s -> publish(note));
        }
        await(() -> consumer.handled.size() == 20);
        assertThat(consumer.handled).containsExactlyElementsOf(
                IntStream.rangeClosed(1, 20).boxed().toList());

        // A redelivery is ignored; a message that always fails, and rubbish, go to the DLQ.
        kafka.send(Topic.ORDER_EVENTS.topicName(), "key", consumer.messages.getFirst());
        transaction.executeWithoutResult(s -> publish(new Note(21, true)));
        kafka.send(Topic.ORDER_EVENTS.topicName(), "key", "not json");
        transaction.executeWithoutResult(s -> publish(new Note(22, false)));

        await(() -> consumer.deadLetters.size() == 2 && consumer.handled.contains(22));
        assertThat(consumer.handled).hasSize(21).doesNotContain(21);

        assertThat(deadLetters.pending(Topic.ORDER_EVENTS, 10))
                .hasSize(2)
                .allSatisfy(letter -> {
                    assertThat(letter.failedGroup()).isEqualTo("notes");
                    assertThat(letter.error()).isNotNull();
                });

        // Once the cause is fixed, replay handles the good message; the rubbish returns to the queue.
        consumer.broken = false;
        assertThat(deadLetters.replay(Topic.ORDER_EVENTS, 10)).isEqualTo(2);
        await(() -> consumer.deadLetters.size() == 3 && consumer.handled.contains(21));
        assertThat(deadLetters.pending(Topic.ORDER_EVENTS, 10))
                .singleElement()
                .satisfies(letter -> assertThat(letter.body()).isEqualTo("not json"));

        // Two groups giving up on one message leave two copies; replay sends it once.
        kafka.send(Topic.deadLetterName(Topic.ORDER_EVENTS.topicName()), "key", "not json").get();
        assertThat(deadLetters.replay(Topic.ORDER_EVENTS, 10)).isEqualTo(1);
    }

    @Test
    void refusesATopicThisServiceDoesNotManage() {
        assertThatThrownBy(() -> deadLetters.pending(Topic.PAYMENT_EVENTS, 10))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void publishingOutsideATransactionIsRefused() {
        assertThatThrownBy(() -> publish(new Note(0, false)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void reportsAnEmptyOutboxOnceEverythingIsSent() throws InterruptedException {
        var meters = new SimpleMeterRegistry();
        metrics.bindTo(meters);
        // A topic the ordering test does not listen to, so the two cannot affect each other.
        new TransactionTemplate(transactionManager).executeWithoutResult(s -> publisher.publish(
                Topic.PAYMENT_EVENTS, "key", UUID.randomUUID().toString(), TestEventType.NOTED, new Note(0, false)));

        await(() -> meters.get(OutboxMetrics.PENDING).gauge().value() == 0);
        assertThat(meters.get(OutboxMetrics.OLDEST_AGE).gauge().value()).isZero();
    }

    private void publish(Note note) {
        publisher.publish(Topic.ORDER_EVENTS, "key", UUID.randomUUID().toString(), TestEventType.NOTED, note);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("timed out").isLessThan(deadline);
            Thread.sleep(50);
        }
    }
}
