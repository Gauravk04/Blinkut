package com.blinkut.common.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;

/** Import into a test to run it against a real Redis. */
@TestConfiguration(proxyBeanMethods = false)
public class RedisTestConfiguration {
    private static final int PORT = 6379;

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>("redis:8-alpine").withExposedPorts(PORT);
    }
}
