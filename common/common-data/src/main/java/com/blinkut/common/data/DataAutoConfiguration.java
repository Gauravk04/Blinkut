package com.blinkut.common.data;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;

@AutoConfiguration(afterName = "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration")
public class DataAutoConfiguration {
    @Bean
    StateTransitions stateTransitions(JdbcClient jdbc) {
        return new StateTransitions(jdbc);
    }
}
