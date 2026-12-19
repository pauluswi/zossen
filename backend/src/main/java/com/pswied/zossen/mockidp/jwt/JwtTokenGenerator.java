package com.pswied.zossen.mockidp.jwt;

import com.pswied.zossen.mockidp.session.MockSession;
import com.pswied.zossen.mockidp.session.MockSessionService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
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
        return generateToken(username, roles, department, mfaAuthenticated, session,
                "openid profile email accounts:read transfers:read transfers:create transfers:approve");
    }

    public String generateToken(String username, List<String> roles, String department,
                                boolean mfaAuthenticated, MockSession session, String scope) {
        long issuedAt = System.currentTimeMillis();
        JwtKeyProvider.PrivateKeyWithId signingKey = keyProvider.getActiveSigningKey();
        return Jwts.builder()
                .setSubject(username)
                .setIssuer("http://localhost:8080")
                .setAudience("zossen-api")
                .setIssuedAt(new Date(issuedAt))
                .setExpiration(new Date(issuedAt + 900_000))
                .setId(session.getId())
                .addClaims(Map.of(
                        "realm_access", Map.of("roles", roles),
                        "scope", scope,
                        "department", department,
                        "amr", mfaAuthenticated ? List.of("pwd", "otp") : List.of("pwd")
                ))
                .setHeaderParam("kid", signingKey.keyId())
                .signWith(signingKey.privateKey(), SignatureAlgorithm.RS256)
                .compact();
    }

    public String generateSimulationToken(MockSession session, String scenario) {
        long issuedAt = System.currentTimeMillis();
        long expiresAt = "token-expired".equals(scenario) ? issuedAt - 60_000 : issuedAt + 900_000;
        var claims = Jwts.builder()
                .setSubject(session.getUsername())
                .setIssuer("token-invalid-issuer".equals(scenario)
                        ? "https://invalid-issuer.local" : "http://localhost:8080")
                .setAudience("token-invalid-audience".equals(scenario)
                        ? "invalid-audience" : "zossen-api")
                .setIssuedAt(new Date(issuedAt))
                .setExpiration(new Date(expiresAt))
                .setId(session.getId())
                .addClaims(Map.of(
                        "realm_access", Map.of("roles", List.of("ROLE_BANK_TELLER")),
                        "scope", "openid profile accounts:read",
                        "department", "BRANCH",
                        "amr", List.of("pwd")
                ));
        JwtKeyProvider.PrivateKeyWithId signingKey = keyProvider.getActiveSigningKey();
        return claims.setHeaderParam("kid", signingKey.keyId())
                .signWith(signingKey.privateKey(), SignatureAlgorithm.RS256)
                .compact();
    }

    public String generateIdToken(String username, String clientId, String nonce, String department,
                                  List<String> roles, boolean mfaAuthenticated, long issuedAtMillis,
                                  String scope) {
        JwtKeyProvider.PrivateKeyWithId signingKey = keyProvider.getActiveSigningKey();
        var claims = Jwts.builder()
                .setSubject(username)
                .setIssuer("http://localhost:8080")
                .setAudience(clientId)
                .setIssuedAt(new Date(issuedAtMillis))
                .setExpiration(new Date(issuedAtMillis + 900_000))
                .claim("nonce", nonce)
                .claim("department", department)
                .claim("realm_access", Map.of("roles", roles))
                .claim("amr", mfaAuthenticated ? List.of("pwd", "otp") : List.of("pwd"))
                .claim("auth_time", issuedAtMillis / 1000)
                .setHeaderParam("kid", signingKey.keyId());
        if (List.of(scope.split("\\s+")).contains("email")) {
            claims.claim("email", username + "@zossen.local")
                    .claim("email_verified", true);
        }
        return claims.signWith(signingKey.privateKey(), SignatureAlgorithm.RS256).compact();
    }
}
