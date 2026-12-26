package com.blinkut.common.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedpandaTestConfiguration;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Outbox, relay, broker, idempotent consumer and dead-letter queue, end to end. */
@SpringBootTest
@Import({PostgresTestConfiguration.class, RedpandaTestConfiguration.class})
class EventPipelineTest {
    enum TestEventType implements EventType { NOTED }

    record Note(int number, boolean poison) {}

    static class NoteConsumer extends IdempotentConsumer<TestEventType, Note> {
        final List<Integer> handled = new CopyOnWriteArrayList<>();
        final List<String> messages = new CopyOnWriteArrayList<>();
        final List<String> deadLetters = new CopyOnWriteArrayList<>();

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
            if (event.payload().poison()) {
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

    @Test
    void deliversInOrderOnceAndDeadLettersWhatFails() throws InterruptedException {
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
