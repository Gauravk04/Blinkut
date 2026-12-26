package com.blinkut.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/** The boundary of a request: sets its correlation ID and writes one log line when it ends. */
public class CorrelationIdFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);

    private final RequestMatcher probes = PathPatternRequestMatcher.withDefaults().matcher("/actuator/**");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = CorrelationId.accept(request.getHeader(CorrelationId.HEADER));
        MDC.put(CorrelationId.LOG_KEY, id);
        response.setHeader(CorrelationId.HEADER, id);
        long started = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            if (!probes.matches(request)) {
                log(request, response, Duration.ofNanos(System.nanoTime() - started));
            }
            MDC.remove(CorrelationId.LOG_KEY);
        }
    }

    private static void log(HttpServletRequest request, HttpServletResponse response, Duration took) {
        Level level = response.getStatus() >= HttpServletResponse.SC_INTERNAL_SERVER_ERROR ? Level.WARN : Level.INFO;
        log.atLevel(level)
                .addKeyValue("method", request.getMethod())
                .addKeyValue("path", request.getRequestURI())
                .addKeyValue("status", response.getStatus())
                .addKeyValue("duration_ms", took.toMillis())
                .log("Request handled");
    }
}
