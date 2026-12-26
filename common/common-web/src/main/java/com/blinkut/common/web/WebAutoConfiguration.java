package com.blinkut.common.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

@AutoConfiguration
@Import(ApiExceptionHandler.class)
public class WebAutoConfiguration {
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    CorrelationIdFilter correlationIdFilter() {
        return new CorrelationIdFilter();
    }
}
