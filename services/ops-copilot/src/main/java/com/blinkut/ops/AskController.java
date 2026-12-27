package com.blinkut.ops;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

@RestController
class AskController {
    private static final Logger log = LoggerFactory.getLogger(AskController.class);
    private static final Duration RETRY_AFTER = Duration.ofSeconds(5);

    /** at is the moment the question is about; without it the most recent minutes are examined. */
    record AskRequest(@NotBlank @Size(max = 500) String question, OffsetDateTime at) {}

    record AskResponse(
            String answer, String model, String note, Instant from, Instant to, List<Evidence> evidence) {}

    private final OpsTools tools;
    private final GeminiExplainer explainer;
    private final OpsProperties properties;
    private final JsonMapper json;

    AskController(OpsTools tools, GeminiExplainer explainer, OpsProperties properties, JsonMapper json) {
        this.tools = tools;
        this.explainer = explainer;
        this.properties = properties;
        this.json = json;
    }

    @RequiresPermission(Permission.OPS_ASK)
    @PostMapping("/api/ops/ask")
    AskResponse ask(@Valid @RequestBody AskRequest request) {
        Duration window = properties.window();
        Instant to = request.at() == null ? Instant.now() : request.at().toInstant().plus(window);
        Instant from = to.minus(window.multipliedBy(2));
        var evidence = new ArrayList<Evidence>();
        evidence.add(overview(from, to));
        var explanation = explainer.explain(request.question(), evidence);
        return new AskResponse(
                explanation.answer(), explanation.model(), explanation.note(), from, to, evidence);
    }

    private Evidence overview(Instant from, Instant to) {
        try {
            var arguments = json.createObjectNode().put("from", from.toString()).put("to", to.toString());
            return new Evidence("incident_overview", arguments, json.readTree(tools.overview(from, to)));
        } catch (RestClientException e) {
            log.warn("Metrics or logs are unavailable", e);
            throw new ApiException(ErrorCode.UNAVAILABLE, RETRY_AFTER);
        }
    }
}
