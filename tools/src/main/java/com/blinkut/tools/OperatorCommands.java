package com.blinkut.tools;

import com.blinkut.common.events.Topic;
import com.blinkut.common.web.TokenService;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

/** Replaying the catalog, asking the ops copilot and handling dead letters. */
public class OperatorCommands {
    private static final Duration ASK_TIMEOUT = Duration.ofMinutes(3); // the model may take several tool calls
    private static final Duration DEAD_LETTER_TIMEOUT = Duration.ofSeconds(30);
    private static final int DEFAULT_LIMIT = 100;

    private enum Action { LIST, REPLAY }

    private final ApiClient api;
    private final TokenService tokens;
    private final String catalogUrl;
    private final String notificationUrl;
    private final String opsUrl;

    OperatorCommands(ApiClient api, TokenService tokens, Map<String, String> environment) {
        this.api = api;
        this.tokens = tokens;
        this.catalogUrl = environment.getOrDefault("CATALOG_URL", "http://localhost:8084");
        this.notificationUrl = environment.getOrDefault("NOTIFICATION_URL", "http://localhost:8085");
        this.opsUrl = environment.getOrDefault("OPS_URL", "http://localhost:8086");
    }

    /** Rebuilds the catalog read model from the event log. */
    void replayCatalog() {
        var response = api.send(HttpMethod.POST, catalogUrl + "/internal/catalog/replay", null,
                authorization("replay-tool"), ApiClient.DEFAULT_TIMEOUT).expect(HttpStatus.OK);
        System.out.println("replaying " + response.required("partitions").asInt() + " partitions");
    }

    void ask(String question, String at) {
        var body = new HashMap<String, String>();
        body.put("question", question);
        if (at != null) {
            body.put("at", at);
        }
        var answer = api.send(HttpMethod.POST, opsUrl + "/api/ops/ask", body, authorization("ask-tool"),
                ASK_TIMEOUT).expect(HttpStatus.OK);
        System.out.println(api.pretty(answer));
    }

    /** Lists or replays the dead-lettered events of a topic; {@code limit} may be null. */
    void deadLetters(String actionName, String topicName, String limit) {
        var action = Command.parse(Action.class, actionName);
        Topic topic;
        int count;
        try {
            topic = Topic.valueOf(topicName);
            count = limit == null ? DEFAULT_LIMIT : Integer.parseInt(limit);
        } catch (IllegalArgumentException e) {
            throw new UsageException();
        }
        var url = consumerUrl(topic) +"/internal/dead-letters" + (action == Action.REPLAY ? "/replay" : "")
                + "?topic=" + topic.name() + "&limit=" + count;
        var response = api.send(action == Action.REPLAY ? HttpMethod.POST : HttpMethod.GET, url, null,
                authorization("dead-letter-tool"), DEAD_LETTER_TIMEOUT).expect(HttpStatus.OK);
        System.out.println(api.pretty(response));
    }

    /** The service that consumes a topic, which also holds its dead letters. */
    private String consumerUrl(Topic topic) {
        return switch (topic) {
            case INVENTORY_EVENTS -> catalogUrl;
            case ORDER_EVENTS -> notificationUrl;
            case PAYMENT_EVENTS -> throw new UsageException();
        };
    }

    private Map<String, String> authorization(String toolName) {
        return ApiClient.bearer(tokens.issueForService(toolName));
    }
}
