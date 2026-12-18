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
import com.nimbusds.jwt.SignedJWT;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.security.interfaces.RSAPublicKey;
import java.text.ParseException;
import java.util.concurrent.ConcurrentHashMap;

/** Validates locally issued JWTs against the persisted signing-key set and active sessions. */
@Configuration
public class JwtSecurityConfig {

    private static final String ISSUER = "http://localhost:8080";
    private static final String API_AUDIENCE = "zossen-api";
    private final JwtKeyProvider jwtKeyProvider;
    private final MockSessionService sessionService;
    private final ConcurrentHashMap<String, JwtDecoder> decoders = new ConcurrentHashMap<>();

    public JwtSecurityConfig(JwtKeyProvider jwtKeyProvider, MockSessionService sessionService) {
        this.jwtKeyProvider = jwtKeyProvider;
        this.sessionService = sessionService;
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> jwt.getAudience().contains(API_AUDIENCE)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Required audience is missing", null));
        OAuth2TokenValidator<Jwt> sessionValidator = jwt ->
                jwt.getId() != null && sessionService.isActive(jwt.getId(), jwt.getSubject())
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(
                                new OAuth2Error("invalid_token", "Session is missing, expired, or revoked", null));

        return token -> {
            final String keyId;
            try {
                keyId = SignedJWT.parse(token).getHeader().getKeyID();
            } catch (ParseException exception) {
                throw new org.springframework.security.oauth2.jwt.JwtException("Malformed JWT", exception);
            }
            if (keyId == null) {
                throw new org.springframework.security.oauth2.jwt.JwtException("JWT key identifier is missing");
            }
            JwtDecoder decoder = decoders.computeIfAbsent(keyId, id -> {
                if (!(jwtKeyProvider.getPublicKey(id) instanceof RSAPublicKey publicKey)) {
                    throw new org.springframework.security.oauth2.jwt.JwtException("Unknown JWT signing key");
                }
                NimbusJwtDecoder rsaDecoder = NimbusJwtDecoder.withPublicKey(publicKey)
                        .signatureAlgorithm(SignatureAlgorithm.RS256)
                        .build();
                rsaDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(ISSUER),
                        audienceValidator,
                        sessionValidator));
                return rsaDecoder;
            });
            return decoder.decode(token);
        };
    }
}
