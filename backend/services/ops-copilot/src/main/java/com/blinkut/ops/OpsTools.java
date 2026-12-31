package com.blinkut.ops;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The read-only tools an operator, or a model working for one, investigates with. */
@Component
public class OpsTools {
    private static final Duration ORDER_LOOKBACK = Duration.ofHours(24);
    private static final String TIME_FORMAT = "ISO-8601 with offset, for example 2026-01-31T20:03:00+05:30";

    private final Telemetry telemetry;
    private final JsonMapper json;
    private final Clock clock = Clock.systemUTC();

    OpsTools(Telemetry telemetry, JsonMapper json) {
        this.telemetry = telemetry;
        this.json = json;
    }

    @Tool(name = "incident_overview", description = "Errors by code, server errors by path, order state changes, "
            + "p95 latency, outbox delay, warnings and failed requests in a time range. Start here.")
    public String incidentOverview(
            @ToolParam(description = TIME_FORMAT) String from,
            @ToolParam(description = TIME_FORMAT) String to) {
        return overview(parse(from), parse(to));
    }

    String overview(Instant from, Instant to) {
        String range = Math.max(1, Duration.between(from, to).toSeconds()) + "s";
        var overview = new LinkedHashMap<String, Object>();
        overview.put("services_that_stopped_answering", telemetry.instant(
                "min_over_time(up{job=\"blinkut\"}[" + range + "]) == 0", to));
        overview.put("errors_by_code", telemetry.instant(
                "sum by (application, code) (increase(blinkut_api_errors_total[" + range + "])) > 0", to));
        overview.put("server_errors", telemetry.instant(
                "sum by (application, uri, status) (increase(http_server_requests_seconds_count{status=~\"5..\"}["
                        + range + "])) > 0", to));
        overview.put("order_state_changes", telemetry.instant(
                "sum by (status) (increase(blinkut_orders_total[" + range + "])) > 0", to));
        overview.put("p95_latency_seconds", telemetry.instant(
                "histogram_quantile(0.95, sum by (application, le) (increase("
                        + "http_server_requests_seconds_bucket{uri!~\"/actuator.*\"}[" + range + "])))", to));
        overview.put("outbox_delay_seconds", telemetry.instant(
                "max by (application) (max_over_time(blinkut_outbox_oldest_age_seconds[" + range + "])) > 1", to));
        String services = "service=~\"" + ServiceName.anyLabel() + "\"";
        overview.put("warnings_and_errors", telemetry.logs("{" + services + ", level=~\"WARN|ERROR\"}", from, to));
        overview.put("failed_requests", telemetry.logs("{" + services + "} | json | status >= 400", from, to));
        return json.writeValueAsString(overview);
    }

    @Tool(name = "query_metrics", description = "Runs a PromQL expression over a time range. Useful metrics: "
            + "http_server_requests_seconds_count{application,uri,status}, blinkut_api_errors_total{application,code}, "
            + "blinkut_orders_total{status}, blinkut_outbox_pending, blinkut_stock_mismatched.")
    public String queryMetrics(
            @ToolParam(description = "PromQL expression") String promql,
            @ToolParam(description = TIME_FORMAT) String from,
            @ToolParam(description = TIME_FORMAT) String to) {
        return json.writeValueAsString(telemetry.range(promql, parse(from), parse(to)));
    }

    @Tool(name = "search_logs", description = "Searches service logs in a time range.")
    public String searchLogs(
            @ToolParam(required = false, description = "Only this service") ServiceName service,
            @ToolParam(required = false, description = "Only this level") LogLevel level,
            @ToolParam(required = false, description = "Only lines containing this text") String text,
            @ToolParam(description = TIME_FORMAT) String from,
            @ToolParam(description = TIME_FORMAT) String to) {
        String selector = "service=~\"" + (service == null ? ServiceName.anyLabel() : service.label()) + "\"";
        if (level != null) {
            selector += ", level=\"" + level.name() + "\"";
        }
        String filter = text == null || text.isEmpty() ? "" : " |= " + json.writeValueAsString(text);
        return json.writeValueAsString(telemetry.logs("{" + selector + "}" + filter, parse(from), parse(to)));
    }

    @Tool(name = "order_timeline", description = "Everything the services logged about one order in the last day.")
    public String orderTimeline(@ToolParam(description = "Order ID") String orderId) {
        String id = UUID.fromString(orderId).toString(); // rejects anything that is not an ID
        Instant now = clock.instant();
        Instant since = now.minus(ORDER_LOOKBACK);
        String services = "{service=~\"" + ServiceName.anyLabel() + "\"}";
        List<Map<String, Object>> mentions = telemetry.logs(services + " |= \"" + id + "\"", since, now);
        // The same request's other lines do not name the order, but share its correlation ID.
        String correlated = mentions.stream()
                .map(line -> line.get("correlation_id"))
                .filter(value -> value != null)
                .map(value -> UUID.fromString(json.convertValue(value, String.class)).toString())
                .distinct()
                .collect(Collectors.joining("|"));
        if (correlated.isEmpty()) {
            return json.writeValueAsString(mentions);
        }
        return json.writeValueAsString(
                telemetry.logs(services + " |~ \"" + id + "|" + correlated + "\"", since, now));
    }

    private static Instant parse(String time) {
        return OffsetDateTime.parse(time).toInstant();
    }
}
