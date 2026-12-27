package com.blinkut.common.web;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@AutoConfiguration(
        afterName = "org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration")
@Import(ApiExceptionHandler.class)
public class WebAutoConfiguration {
    private static final String SERVER_REQUESTS_METRIC = "http.server.requests";

    @Bean
    ErrorCounter errorCounter(ObjectProvider<MeterRegistry> meters) {
        return new ErrorCounter(meters.getIfAvailable(SimpleMeterRegistry::new));
    }

    /** Latency buckets for every HTTP service, so percentiles can be computed across instances. */
    @Bean
    MeterFilter requestLatencyHistogram() {
        return new MeterFilter() {
            @Override
            public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                if (!Objects.equals(id.getName(), SERVER_REQUESTS_METRIC)) {
                    return config;
                }
                return DistributionStatisticConfig.builder().percentilesHistogram(true).build().merge(config);
            }
        };
    }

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

    /** Runs before security, so refused requests also carry and log their correlation ID. */
    @Bean
    FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
        var registration = new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
