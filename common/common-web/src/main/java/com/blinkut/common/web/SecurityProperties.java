package com.blinkut.common.web;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("blinkut.security")
public record SecurityProperties(
        String jwtSecret,
        @DefaultValue("2h") Duration tokenTtl,
        @DefaultValue List<String> publicPaths) {}
