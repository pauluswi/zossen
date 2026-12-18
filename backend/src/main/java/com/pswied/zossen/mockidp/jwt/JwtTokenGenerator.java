package com.pswied.zossen.mockidp.jwt;

import io.jsonwebtoken.Jwts;
import com.pswied.zossen.mockidp.session.MockSession;
import com.pswied.zossen.mockidp.session.MockSessionService;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.Map;

@Component
public class JwtTokenGenerator {

    private final JwtKeyProvider keyProvider;
    private final MockSessionService sessionService;

    public JwtTokenGenerator(JwtKeyProvider keyProvider, MockSessionService sessionService) {
        this.keyProvider = keyProvider;
        this.sessionService = sessionService;
    }

    public String generateToken(String username, List<String> roles) {
        long now = System.currentTimeMillis();
        long expiry = now + 3600000;
        MockSession session = sessionService.create(username, new Date(expiry).toInstant());
        return generateToken(username, roles, "UNKNOWN", false, session);
    }

    public String generateToken(String username, List<String> roles, String department,
                                boolean mfaAuthenticated, MockSession session) {
        long issuedAt = session.getCreatedAt().toEpochMilli();
        return Jwts.builder()
                .setSubject(username)
                .setIssuer("http://localhost:8080/mock-idp")
                .setIssuedAt(new Date(issuedAt))
                .setExpiration(Date.from(session.getExpiresAt()))
                .setId(session.getId())
                .addClaims(Map.of(
                        "realm_access", Map.of("roles", roles),
                        "scope", "openid profile email",
                        "department", department,
                        "amr", mfaAuthenticated ? List.of("pwd", "otp") : List.of("pwd")
                ))
                .signWith(keyProvider.getSecretKey())
                .compact();
    }
}
