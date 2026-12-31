package com.suraj.rag.documentprocessing.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.rag.documentprocessing.properties.JwtSecurityProperties;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class JwtSettingsTest {

    private static Jwt token(List<String> audience) {
        Jwt.Builder builder =
                Jwt.withTokenValue("t")
                        .header("alg", "RS256")
                        .subject("user-1")
                        .issuedAt(Instant.EPOCH)
                        .expiresAt(Instant.EPOCH.plusSeconds(60));
        if (audience != null) {
            builder.audience(audience);
        }
        return builder.build();
    }

    @Test
    void onlyTokensForThisPlatformAreAccepted() {
        var validator = SecurityConfig.audienceValidator("rag-platform");

        assertThat(validator.validate(token(List.of("rag-platform"))).hasErrors()).isFalse();
        assertThat(validator.validate(token(List.of("other"))).hasErrors()).isTrue();
        assertThat(validator.validate(token(null)).hasErrors()).isTrue();
    }

    @Test
    void theKeyAddressComesFromTheIssuerUnlessSet() {
        JwtSecurityProperties properties = new JwtSecurityProperties();
        properties.setIssuerUri("http://auth.test//");
        assertThat(properties.resolvedJwkSetUri())
                .isEqualTo("http://auth.test/.well-known/jwks.json");

        properties.setJwkSetUri(" ");
        assertThat(properties.resolvedJwkSetUri())
                .isEqualTo("http://auth.test/.well-known/jwks.json");

        properties.setJwkSetUri("http://keys.test/jwks");
        assertThat(properties.resolvedJwkSetUri()).isEqualTo("http://keys.test/jwks");
    }
}
