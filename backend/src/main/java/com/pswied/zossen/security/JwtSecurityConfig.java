package com.pswied.zossen.security;

import com.pswied.zossen.mockidp.jwt.JwtKeyProvider;
import com.pswied.zossen.mockidp.session.MockSessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Configures the JWT Decoder to use the same key as the Mock IdP.
 * In a real scenario, this would use a JWK Set URI.
 */
@Configuration
public class JwtSecurityConfig {

    private final JwtKeyProvider jwtKeyProvider;
    private final MockSessionService sessionService;

    public JwtSecurityConfig(JwtKeyProvider jwtKeyProvider, MockSessionService sessionService) {
        this.jwtKeyProvider = jwtKeyProvider;
        this.sessionService = sessionService;
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtKeyProvider.getSecretKey()).build();
        OAuth2TokenValidator<Jwt> sessionValidator = jwt -> {
            if (jwt.getId() != null && sessionService.isActive(jwt.getId(), jwt.getSubject())) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Session is missing, expired, or revoked", null));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer("http://localhost:8080/mock-idp"),
                sessionValidator));
        return decoder;
    }
}
