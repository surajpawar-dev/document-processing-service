package com.suraj.groundly.documentprocessing.config;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.platform.security.ProblemSecurityHandlers;
import com.suraj.groundly.documentprocessing.properties.JwtSecurityProperties;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfigurationSource;

/**
 * With {@code SECURITY_JWT_ENABLED=true} every API call needs a token from groundly-auth-service: a
 * person's token from the UI, or the embedding service's own token when it reads chunks. Health,
 * metrics and the API docs stay open. SQS listeners are not affected.
 */
@Configuration
public class SecurityConfig {

    private static final String[] OPEN_PATHS = {
        ApplicationConstants.ACTUATOR_HEALTH_ROOT,
        ApplicationConstants.ACTUATOR_HEALTH,
        ApplicationConstants.ACTUATOR_INFO,
        ApplicationConstants.ACTUATOR_PROMETHEUS,
        ApplicationConstants.OPENAPI,
        ApplicationConstants.SWAGGER_UI,
        ApplicationConstants.SWAGGER_HTML,
        ApplicationConstants.ERROR
    };

    private static final String INVALID_TOKEN = "invalid_token";
    private static final String WRONG_AUDIENCE = "The token is not meant for this platform";

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtSecurityProperties properties,
            ProblemSecurityHandlers problemHandlers,
            CorsConfigurationSource corsConfigurationSource)
            throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(problemHandlers.entryPoint())
                                        .accessDeniedHandler(problemHandlers.accessDeniedHandler()))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (properties.isEnabled()) {
            http.authorizeHttpRequests(
                            auth ->
                                    auth.requestMatchers(OPEN_PATHS)
                                            .permitAll()
                                            .anyRequest()
                                            .authenticated())
                    .oauth2ResourceServer(
                            oauth2 ->
                                    oauth2.jwt(Customizer.withDefaults())
                                            .authenticationEntryPoint(problemHandlers.entryPoint())
                                            .accessDeniedHandler(
                                                    problemHandlers.accessDeniedHandler()));
        } else {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }
        return http.build();
    }

    /** Keys are fetched on the first request and cached, so startup does not wait for auth. */
    @Bean
    @ConditionalOnProperty(prefix = "security.jwt", name = "enabled", havingValue = "true")
    JwtDecoder jwtDecoder(JwtSecurityProperties properties) {
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withJwkSetUri(properties.resolvedJwkSetUri()).build();
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(properties.getIssuerUri()),
                        audienceValidator(properties.getAudience())));
        return decoder;
    }

    /** Accepts only tokens issued for this platform. */
    static OAuth2TokenValidator<Jwt> audienceValidator(String audience) {
        return jwt -> {
            List<String> audiences = jwt.getAudience();
            return audiences != null && audiences.contains(audience)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(
                            new OAuth2Error(INVALID_TOKEN, WRONG_AUDIENCE, null));
        };
    }
}
