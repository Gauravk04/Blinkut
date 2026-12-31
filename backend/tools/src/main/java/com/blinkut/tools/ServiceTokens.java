package com.blinkut.tools;

import com.blinkut.common.web.TokenService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.FileSystemResource;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Short-lived service tokens for the operator commands. */
public final class ServiceTokens {
    private static final String SECRET_VARIABLE = "JWT_SECRET";
    private static final String SECRET_PROPERTY = "blinkut.security.jwt-secret";
    private static final Duration TTL = Duration.ofMinutes(1);

    private ServiceTokens() {}

    /** Signs with JWT_SECRET from the environment or, without it, with the secret in the local config file. */
    static TokenService load(Map<String, String> environment, Path config) {
        var secret = environment.getOrDefault(SECRET_VARIABLE, "");
        if (secret.isEmpty() && Files.exists(config)) {
            var yaml = new YamlPropertiesFactoryBean();
            yaml.setResources(new FileSystemResource(config));
            secret = yaml.getObject().getProperty(SECRET_PROPERTY, "");
        }
        Checks.require(!secret.isEmpty(),
                () -> "set " + SECRET_PROPERTY + " in " + config + " or the " + SECRET_VARIABLE + " variable");
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key)), TTL);
    }
}
