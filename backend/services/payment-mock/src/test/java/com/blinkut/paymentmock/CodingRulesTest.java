package com.blinkut.paymentmock;

import com.blinkut.common.test.CodingRules;
import org.junit.jupiter.api.Test;

class CodingRulesTest {
    @Test
    void noStringMatching() {
        CodingRules.assertNoStringMatching("com.blinkut");
    }

    @Test
    void everyEndpointDeclaresAccess() {
        CodingRules.assertEveryEndpointDeclaresAccess("com.blinkut");
    }
}
