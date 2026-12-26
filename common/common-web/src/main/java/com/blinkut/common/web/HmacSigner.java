package com.blinkut.common.web;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signed payloads in the form {@code t=<unix seconds>,v1=<hex HMAC-SHA256(secret, "<t>.<body>")>}.
 */
public class HmacSigner {
    private enum Part { t, v1 }

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;
    private final Duration tolerance;
    private final Clock clock;

    public HmacSigner(String secret, Duration tolerance, Clock clock) {
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
        this.tolerance = tolerance;
        this.clock = clock;
    }

    public String sign(byte[] body, Instant at) {
        long seconds = at.getEpochSecond();
        return Part.t + "=" + seconds + "," + Part.v1 + "=" + HexFormat.of().formatHex(mac(seconds, body));
    }

    /** False when the header is missing, malformed, too old or too new, or the signature is wrong. */
    public boolean verify(byte[] body, String header) {
        if (header == null) {
            return false;
        }
        try {
            Map<Part, String> parts = parse(header);
            long seconds = Long.parseLong(parts.get(Part.t));
            Duration age = Duration.between(Instant.ofEpochSecond(seconds), clock.instant()).abs();
            // MessageDigest.isEqual takes the same time wherever the values differ.
            return age.compareTo(tolerance) <= 0
                    && MessageDigest.isEqual(mac(seconds, body), HexFormat.of().parseHex(parts.get(Part.v1)));
        } catch (IllegalArgumentException | NullPointerException | ArrayIndexOutOfBoundsException e) {
            return false;
        }
    }

    private static Map<Part, String> parse(String header) {
        var parts = new EnumMap<Part, String>(Part.class);
        for (String item : header.split(",")) {
            String[] pair = item.split("=", 2);
            parts.put(Part.valueOf(pair[0].trim()), pair[1].trim());
        }
        return parts;
    }

    private byte[] mac(long seconds, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            mac.update((seconds + ".").getBytes(StandardCharsets.UTF_8));
            return mac.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
