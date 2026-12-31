package com.blinkut.common.events;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Operator endpoints for the topics a service lists in {@code blinkut.events.dead-letter-topics}. */
@RestController
@RequestMapping("/internal/dead-letters")
class DeadLetterController {
    private static final String DEFAULT_LIMIT = "100";
    private static final int MAX_LIMIT = 500;

    record Pending(List<DeadLetters.DeadLetter> messages) {}

    record Replayed(int replayed) {}

    private final DeadLetters deadLetters;

    DeadLetterController(DeadLetters deadLetters) {
        this.deadLetters = deadLetters;
    }

    @RequiresPermission(Permission.DEAD_LETTER_MANAGE)
    @GetMapping
    Pending pending(@RequestParam Topic topic, @RequestParam(defaultValue = DEFAULT_LIMIT) int limit) {
        return new Pending(deadLetters.pending(topic, checked(limit)));
    }

    @RequiresPermission(Permission.DEAD_LETTER_MANAGE)
    @PostMapping("/replay")
    Replayed replay(@RequestParam Topic topic, @RequestParam(defaultValue = DEFAULT_LIMIT) int limit) {
        return new Replayed(deadLetters.replay(topic, checked(limit)));
    }

    private static int checked(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        return limit;
    }
}
