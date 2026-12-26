package com.blinkut.common.idempotency;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration(afterName = {
        "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
        "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration"})
public class IdempotencyAutoConfiguration {
    @Bean
    IdempotencyExecutor idempotencyExecutor(
            JdbcClient jdbc, JsonMapper json, PlatformTransactionManager transactionManager) {
        return new IdempotencyExecutor(jdbc, json, transactionManager);
    }
}
