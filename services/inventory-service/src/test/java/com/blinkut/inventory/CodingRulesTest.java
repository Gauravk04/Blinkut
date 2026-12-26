package com.blinkut.inventory;

import com.blinkut.common.test.CodingRules;
import org.junit.jupiter.api.Test;

class CodingRulesTest {
    @Test
    void noStringMatching() {
        CodingRules.assertNoStringMatching("com.blinkut");
    }
}
