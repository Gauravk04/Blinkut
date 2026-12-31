package com.blinkut.storefront.web;

import com.blinkut.common.web.SecurityProperties;
import com.blinkut.common.web.TokenService;
import com.blinkut.storefront.StorefrontProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * A shopper without an account: a signed token in an HTTP-only cookie, which scripts cannot read.
 * SameSite=Lax keeps other sites from using it.
 */
@Component
class Session {
    private static final String COOKIE = "blinkut_session";
    private static final String PATH = "/api/v1";

    private final TokenService tokens;
    private final JwtDecoder decoder;
    private final SecurityProperties security;
    private final boolean secure;

    Session(TokenService tokens, JwtDecoder decoder, SecurityProperties security, StorefrontProperties properties) {
        this.tokens = tokens;
        this.decoder = decoder;
        this.security = security;
        this.secure = properties.secureCookie();
    }

    Optional<String> userId(HttpServletRequest request) {
        return Optional.ofNullable(WebUtils.getCookie(request, COOKIE))
                .flatMap(cookie -> {
                    try {
                        return Optional.of(decoder.decode(cookie.getValue()).getSubject());
                    } catch (JwtException e) {
                        return Optional.empty(); // expired or not ours: the same as none
                    }
                });
    }

    /** The current shopper, or a new one whose cookie is added to the response. */
    String open(HttpServletRequest request, HttpServletResponse response) {
        return userId(request).orElseGet(() -> {
            String userId = "web-" + UUID.randomUUID();
            var cookie = ResponseCookie.from(COOKIE, tokens.issue(userId))
                    .httpOnly(true)
                    .secure(secure)
                    .sameSite("Lax")
                    .path(PATH)
                    .maxAge(security.tokenTtl())
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
            return userId;
        });
    }
}
