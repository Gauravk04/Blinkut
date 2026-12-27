package com.blinkut.ops;

import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the telemetry is and how much of it to read. window is how far on each side of the asked
 * time the first look goes; timeZone is how a time like "20:03" in a question is understood.
 */
@ConfigurationProperties("blinkut.ops")
public record OpsProperties(
        @DefaultValue("http://localhost:9090") String prometheusUrl,
        @DefaultValue("http://localhost:3100") String lokiUrl,
        @DefaultValue("5s") Duration timeout,
        @DefaultValue("UTC") ZoneId timeZone,
        @DefaultValue("5m") Duration window,
        @DefaultValue("40") int maxLogLines,
        @DefaultValue("20") int maxSeries,
        @DefaultValue Gemini gemini) {

    /**
     * Without an apiKey the evidence is still collected, but nothing explains it. The models are
     * tried in order, so a busy one does not leave the question unanswered.
     */
    public record Gemini(
            @DefaultValue("") String apiKey,
            @DefaultValue({"gemini-3.5-flash", "gemini-3.5-flash-lite"}) List<String> models,
            @DefaultValue("https://generativelanguage.googleapis.com") String baseUrl,
            @DefaultValue("30s") Duration timeout,
            @DefaultValue("4") int maxToolRounds) {}
}
