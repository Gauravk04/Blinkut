package com.blinkut.common.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.redpanda.RedpandaContainer;

/** Import into a test to run it against a real broker. */
@TestConfiguration(proxyBeanMethods = false)
public class RedpandaTestConfiguration {
    @Bean
    @ServiceConnection
    RedpandaContainer redpanda() {
        return new RedpandaContainer("redpandadata/redpanda:latest");
    }
}
