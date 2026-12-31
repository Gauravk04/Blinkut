package com.blinkut.ops;

import com.blinkut.common.web.ServiceClients;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Read-only access to Prometheus and Loki. */
@Component
class Telemetry {
    private static final int RANGE_POINTS = 30;
    private static final Duration MIN_STEP = Duration.ofSeconds(5);

    private final RestClient prometheus;
    private final RestClient loki;
    private final OpsProperties properties;
    private final JsonMapper json;

    Telemetry(ServiceClients clients, OpsProperties properties, JsonMapper json) {
        this.prometheus = clients.create(properties.prometheusUrl(), properties.timeout());
        this.loki = clients.create(properties.lokiUrl(), properties.timeout());
        this.properties = properties;
        this.json = json;
    }

    /** The value of each series of a PromQL expression at one moment. */
    List<JsonNode> instant(String promql, Instant at) {
        return series(prometheus.get()
                .uri("/api/v1/query?query={query}&time={time}", promql, at.getEpochSecond())
                .retrieve()
                .body(JsonNode.class));
    }

    /** The values of each series of a PromQL expression over a time range. */
    List<JsonNode> range(String promql, Instant from, Instant to) {
        Duration step = Duration.between(from, to).dividedBy(RANGE_POINTS);
        long seconds = Math.max(step.toSeconds(), MIN_STEP.toSeconds());
        return series(prometheus.get()
                .uri("/api/v1/query_range?query={query}&start={start}&end={end}&step={step}",
                        promql, from.getEpochSecond(), to.getEpochSecond(), seconds)
                .retrieve()
                .body(JsonNode.class));
    }

    /** The newest matching log lines of the range, oldest first. */
    List<Map<String, Object>> logs(String logql, Instant from, Instant to) {
        JsonNode response = loki.get()
                .uri("/loki/api/v1/query_range?query={query}&start={start}&end={end}&limit={limit}",
                        logql, nanos(from), nanos(to), properties.maxLogLines())
                .retrieve()
                .body(JsonNode.class);
        record Line(long at, Map<String, Object> fields) {}
        var lines = new ArrayList<Line>();
        for (JsonNode stream : response.path("data").path("result")) {
            String service = stream.path("stream").path("service").asString("");
            for (JsonNode value : stream.path("values")) {
                lines.add(new Line(Long.parseLong(value.get(0).asString()), fields(service, value.get(1).asString())));
            }
        }
        return lines.stream().sorted(Comparator.comparingLong(Line::at)).map(Line::fields).toList();
    }

    /** Keeps what explains a problem and drops the logging boilerplate. */
    private Map<String, Object> fields(String service, String line) {
        var fields = new LinkedHashMap<String, Object>();
        fields.put("service", service);
        try {
            JsonNode entry = json.readTree(line);
            fields.put("time", entry.path("@timestamp").asString(""));
            fields.put("level", entry.path("log").path("level").asString(""));
            entry.properties().forEach(property -> {
                if (property.getValue().isValueNode()) {
                    fields.putIfAbsent(property.getKey(), property.getValue());
                }
            });
            fields.remove("@timestamp");
            JsonNode error = entry.path("error");
            if (!error.isMissingNode()) {
                fields.put("error_type", error.path("type").asString(""));
                fields.put("error_message", error.path("message").asString(""));
            }
        } catch (JacksonException e) {
            fields.put("message", line); // not a JSON line
        }
        return fields;
    }

    private List<JsonNode> series(JsonNode response) {
        var series = new ArrayList<JsonNode>();
        for (JsonNode result : response.path("data").path("result")) {
            if (series.size() == properties.maxSeries()) {
                break;
            }
            series.add(result);
        }
        return series;
    }

    private static long nanos(Instant instant) {
        return instant.getEpochSecond() * 1_000_000_000L + instant.getNano();
    }
}
