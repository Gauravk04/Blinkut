package com.blinkut.common.web;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/** Issues the tokens clients send as "Authorization: Bearer ...". */
public class TokenService {
    private final JwtEncoder encoder;
    private final Duration ttl;

    public TokenService(JwtEncoder encoder, Duration ttl) {
        this.encoder = encoder;
        this.ttl = ttl;
    }

    public String issue(String userId) {
        return issue(userId, Role.USER);
    }

    /** For calls between services, which may use the /internal endpoints. */
    public String issueForService(String serviceName) {
        return issue(serviceName, Role.SERVICE);
    }

    private String issue(String subject, Role role) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(subject)
                .claim(Role.CLAIM, List.of(role.name()))
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
