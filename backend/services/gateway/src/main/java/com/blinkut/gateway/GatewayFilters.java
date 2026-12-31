package com.blinkut.gateway;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.CorrelationId;
import com.blinkut.common.web.ErrorCode;
import java.io.UncheckedIOException;
import java.security.Principal;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.function.HandlerFilterFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

/** What happens to a request on its way to a backend. */
@Component
public class GatewayFilters {
    private static final Logger log = LoggerFactory.getLogger(GatewayFilters.class);
    private static final Duration SHED_RETRY_AFTER = Duration.ofSeconds(1);
    private static final Duration DOWN_RETRY_AFTER = Duration.ofSeconds(2);

    private final RateLimiter limiter;
    private final GatewaySettings settings;

    GatewayFilters(RateLimiter limiter, GatewaySettings settings) {
        this.limiter = limiter;
        this.settings = settings;
    }

    /** Limits each signed-in user. Public endpoints have no caller to count. */
    public HandlerFilterFunction<ServerResponse, ServerResponse> rateLimit() {
        return (request, next) -> {
            Principal caller = request.servletRequest().getUserPrincipal();
            if (caller != null) {
                Duration wait = limiter.tryAcquire(caller.getName());
                if (wait.isPositive()) {
                    throw new ApiException(ErrorCode.OVERLOADED, wait.plusMillis(999));
                }
            }
            return next.handle(request);
        };
    }

    /**
     * One per backend: caps the requests waiting on it, so a slow backend sheds its own load and
     * the others keep working.
     */
    public HandlerFilterFunction<ServerResponse, ServerResponse> bulkhead(String backend) {
        var slots = new Semaphore(settings.maxConcurrentPerBackend());
        return (request, next) -> {
            if (!slots.tryAcquire()) {
                throw new ApiException(ErrorCode.OVERLOADED, SHED_RETRY_AFTER);
            }
            try {
                return next.handle(request);
            } catch (RestClientException | UncheckedIOException e) {
                log.atWarn()
                        .addKeyValue("backend", backend)
                        .addKeyValue("cause", e.getMessage())
                        .log("Backend unavailable");
                throw new ApiException(ErrorCode.UNAVAILABLE, DOWN_RETRY_AFTER);
            } finally {
                slots.release();
            }
        };
    }

    /** Sends the correlation ID on, so one ID follows the request through every service. */
    public Function<ServerRequest, ServerRequest> correlationId() {
        return request -> ServerRequest.from(request)
                .headers(headers -> headers.set(CorrelationId.HEADER, CorrelationId.current()))
                .build();
    }
}
