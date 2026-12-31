package com.blinkut.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.blinkut.common.test.Concurrently;
import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class IdempotencyExecutorTest {
    @SpringBootApplication
    static class App {}

    record Request(String item) {}

    record Response(UUID id) {}

    @Autowired IdempotencyExecutor executor;

    private final AtomicInteger runs = new AtomicInteger();

    @Test
    void concurrentRepeatsRunTheActionOnce() {
        String key = UUID.randomUUID().toString();

        var responses = Concurrently.run(20, i -> () -> run(key, new Request("a")));

        assertThat(runs).hasValue(1);
        assertThat(responses).containsOnly(responses.getFirst());
    }

    @Test
    void sameKeyWithADifferentRequestIsRefused() {
        String key = UUID.randomUUID().toString();
        run(key, new Request("a"));

        assertThatThrownBy(() -> run(key, new Request("b")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.IDEMPOTENCY_MISMATCH));
    }

    @Test
    void failedActionCanBeRetried() {
        String key = UUID.randomUUID().toString();
        assertThatThrownBy(() -> executor.execute("test", key, new Request("a"), Response.class, () -> {
            throw new ApiException(ErrorCode.INVALID_STATE);
        })).isInstanceOf(ApiException.class);

        assertThat(run(key, new Request("a"))).isNotNull();
    }

    private Response run(String key, Request request) {
        return executor.execute("test", key, request, Response.class, () -> {
            runs.incrementAndGet();
            return new Response(UUID.randomUUID());
        });
    }
}
