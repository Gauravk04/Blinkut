package com.blinkut.common.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@AutoConfiguration(
        afterName = "org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration")
@Import(ApiExceptionHandler.class)
public class WebAutoConfiguration {
    @Bean
    @ConditionalOnBean(RestClient.Builder.class)
    ServiceClients serviceClients(RestClient.Builder builder) {
        return new ServiceClients(builder);
    }

    @Bean
    WebMvcConfigurer permissionChecks() {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new PermissionInterceptor());
            }
        };
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    CorrelationIdFilter correlationIdFilter() {
        return new CorrelationIdFilter();
    }
}
