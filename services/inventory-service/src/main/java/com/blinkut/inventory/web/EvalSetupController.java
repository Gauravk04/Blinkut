package com.blinkut.inventory.web;

import com.blinkut.common.web.PublicEndpoint;
import com.blinkut.common.web.TokenService;
import com.blinkut.inventory.domain.ReservationService;
import com.blinkut.inventory.domain.StockKey;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Test hook for the automated evaluation. Exists only when EVAL_MODE=true. */
@RestController
@ConditionalOnBooleanProperty("blinkut.eval.enabled")
class EvalSetupController {
    record SetupRequest(
            @NotBlank @Size(max = 64) String storeId,
            @NotBlank @Size(max = 64) String productId,
            @Min(0) @Max(1_000_000) int stock,
            @Min(0) @Max(10_000) int users) {}

    record EvalUser(String id, String token) {}

    record SetupResponse(List<EvalUser> users) {}

    private final ReservationService service;
    private final TokenService tokens;

    EvalSetupController(ReservationService service, TokenService tokens) {
        this.service = service;
        this.tokens = tokens;
    }

    @PublicEndpoint
    @PostMapping("/api/eval/setup")
    SetupResponse setup(@Valid @RequestBody SetupRequest request) {
        service.seed(new StockKey(request.storeId(), request.productId()), request.stock());
        List<EvalUser> users = Stream.generate(() -> "eval-" + UUID.randomUUID())
                .limit(request.users())
                .map(id -> new EvalUser(id, tokens.issue(id)))
                .toList();
        return new SetupResponse(users);
    }
}
