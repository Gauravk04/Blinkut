package com.blinkut.common.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class HmacSignerTest {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final HmacSigner signer =
            new HmacSigner("secret", Duration.ofMinutes(5), Clock.fixed(now, ZoneOffset.UTC));
    private final byte[] body = "{\"a\":1}".getBytes(UTF_8);

    @Test
    void acceptsItsOwnSignature() {
        assertThat(signer.verify(body, signer.sign(body, now))).isTrue();
    }

    @Test
    void matchesTheDocumentedFormat() {
        // Expected value computed with: openssl dgst -sha256 -hmac secret
        assertThat(signer.sign(body, now)).isEqualTo(
                "t=1767225600,v1=96a067a1c95eb143fc00b9097bcfcbcd5456adda508c443ff219748e764dbed7");
    }

    @Test
    void rejectsChangedBodyOldTimestampAndRubbish() {
        String header = signer.sign(body, now);
        assertThat(signer.verify("{\"a\":2}".getBytes(UTF_8), header)).isFalse();
        assertThat(signer.verify(body, signer.sign(body, now.minus(Duration.ofMinutes(6))))).isFalse();
        for (String bad : new String[] {null, "", "t=abc,v1=00", "t=1767225600", "v1=zz", "nonsense"}) {
            assertThat(signer.verify(body, bad)).as("%s", bad).isFalse();
        }
    }
}
