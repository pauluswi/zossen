package com.pswied.zossen.mockidp;

import com.pswied.zossen.mockidp.jwt.JwtKeyProvider;
import com.pswied.zossen.mockidp.jwt.JwtTokenGenerator;
import com.pswied.zossen.mockidp.session.MockRefreshToken;
import com.pswied.zossen.mockidp.session.MockRefreshTokenRepository;
import com.pswied.zossen.mockidp.session.MockSession;
import com.pswied.zossen.mockidp.session.MockSessionService;
import com.pswied.zossen.mockidp.user.MockUser;
import com.pswied.zossen.mockidp.user.MockUserRepository;
import com.pswied.zossen.ztrust.audit.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static com.pswied.zossen.mockidp.MockIdpService.AuthenticatedIdentity;
import static com.pswied.zossen.mockidp.OidcDtos.*;

@Service
public class OidcService {

    public static final String ISSUER = "http://localhost:8080";
    public static final String CLIENT_ID = "zossen-ui";
    private static final long SESSION_SECONDS = 86_400;
    private static final long CODE_SECONDS = 120;
    private static final Pattern CODE_VERIFIER = Pattern.compile("[A-Za-z0-9._~-]{43,128}");
    private static final Pattern CODE_CHALLENGE = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final MockIdpService mockIdpService;
    private final JwtTokenGenerator tokenGenerator;
    private final JwtKeyProvider keyProvider;
    private final MockSessionService sessionService;
    private final MockUserRepository userRepository;
    private final MockRefreshTokenRepository refreshTokenRepository;
    private final JwtDecoder jwtDecoder;
    private final AuditService auditService;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, PendingAuthorization> pendingMfa = new ConcurrentHashMap<>();
    private final Map<String, AuthorizationCode> authorizationCodes = new ConcurrentHashMap<>();

    public OidcService(MockIdpService mockIdpService, JwtTokenGenerator tokenGenerator,
                       JwtKeyProvider keyProvider, MockSessionService sessionService,
                       MockUserRepository userRepository, MockRefreshTokenRepository refreshTokenRepository,
                       JwtDecoder jwtDecoder, AuditService auditService) {
        this.mockIdpService = mockIdpService;
        this.tokenGenerator = tokenGenerator;
        this.keyProvider = keyProvider;
        this.sessionService = sessionService;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtDecoder = jwtDecoder;
        this.auditService = auditService;
    }

    public Map<String, Object> discoveryDocument() {
        return Map.ofEntries(
                Map.entry("issuer", ISSUER),
                Map.entry("authorization_endpoint", ISSUER + "/oauth2/authorize"),
                Map.entry("token_endpoint", ISSUER + "/oauth2/token"),
                Map.entry("userinfo_endpoint", ISSUER + "/userinfo"),
                Map.entry("jwks_uri", ISSUER + "/oauth2/jwks"),
                Map.entry("revocation_endpoint", ISSUER + "/oauth2/revoke"),
                Map.entry("response_types_supported", List.of("code")),
                Map.entry("grant_types_supported", List.of("authorization_code", "refresh_token")),
                Map.entry("subject_types_supported", List.of("public")),
                Map.entry("id_token_signing_alg_values_supported", List.of("RS256")),
                Map.entry("token_endpoint_auth_methods_supported", List.of("none")),
                Map.entry("code_challenge_methods_supported", List.of("S256")),
                Map.entry("scopes_supported", List.of("openid", "profile", "email", "accounts:read",
                        "transfers:read", "transfers:create", "transfers:approve"))
        );
    }

    public Map<String, Object> jwksDocument() {
        return Map.of("keys", keyProvider.getPublicJwks());
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthorizationResponse authorize(AuthorizationRequest request) {
        validateAuthorizationRequest(request);
        pruneExpired();
        MockIdpService.AuthorizationAuthentication authentication =
                mockIdpService.beginAuthorization(request.username(), request.password());
        PendingAuthorization pending = new PendingAuthorization(
                request.client_id(), request.redirect_uri(), request.scope(), request.state(),
                request.nonce(), request.code_challenge(), Instant.now().plusSeconds(CODE_SECONDS));
        if (authentication.requiresMfa()) {
            pendingMfa.put(authentication.challengeId(), pending);
            return AuthorizationResponse.mfaRequired(request.state(), request.redirect_uri(),
                    authentication.challengeId(), authentication.demoOtp());
        }
        return issueAuthorizationCode(authentication.identity(), pending);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthorizationResponse completeAuthorizationMfa(AuthorizationMfaRequest request) {
        if (request.challenge_id() == null || request.challenge_id().isBlank()) {
            throw badRequest("challenge_id is required");
        }
        PendingAuthorization pending = pendingMfa.get(request.challenge_id());
        if (pending == null || pending.expiresAt().isBefore(Instant.now())) {
            pendingMfa.remove(request.challenge_id());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authorization challenge is invalid or expired");
        }
        AuthenticatedIdentity identity =
                mockIdpService.verifyAuthorizationMfa(request.challenge_id(), request.otp());
        pendingMfa.remove(request.challenge_id());
        return issueAuthorizationCode(identity, pending);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public TokenResponse exchange(TokenRequest request) {
        validateClient(request.client_id());
        if ("authorization_code".equals(request.grant_type())) {
            return exchangeAuthorizationCode(request);
        }
        if ("refresh_token".equals(request.grant_type())) {
            return refresh(request);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported grant_type");
    }

    @Transactional
    public void revoke(RevocationRequest request) {
        validateClient(request.client_id());
        if (request.token() == null || request.token().isBlank()) {
            throw badRequest("token is required");
        }
        String hash = sha256(request.token());
        MockRefreshToken refreshToken = refreshTokenRepository.findById(hash).orElse(null);
        if (refreshToken != null) {
            revokeRefreshToken(refreshToken);
            auditService.logTransaction(refreshToken.getUsername(), "TOKEN_REVOKED",
                    refreshToken.getSessionId(), "SUCCESS", "Refresh token and session revoked");
            return;
        }
        org.springframework.security.oauth2.jwt.Jwt jwt;
        try {
            jwt = jwtDecoder.decode(request.token());
        } catch (JwtException exception) {
            return;
        }
        sessionService.revoke(jwt.getId());
        auditService.logTransaction(jwt.getSubject(), "TOKEN_REVOKED", jwt.getId(), "SUCCESS",
                "Access token session revoked");
    }

    public Map<String, Object> userInfo(org.springframework.security.oauth2.jwt.Jwt jwt) {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("sub", jwt.getSubject());
        List<String> scopes = List.of(jwt.getClaimAsString("scope").split("\\s+"));
        if (scopes.contains("profile")) {
            result.put("preferred_username", jwt.getSubject());
            result.put("department", jwt.getClaimAsString("department"));
            result.put("realm_access", jwt.getClaim("realm_access"));
        }
        if (scopes.contains("email")) {
            result.put("email", jwt.getSubject() + "@zossen.local");
            result.put("email_verified", true);
        }
        return result;
    }

    @Transactional
    public String rotateSigningKey(String actor) {
        String keyId = keyProvider.rotate();
        auditService.logTransaction(actor, "SIGNING_KEY_ROTATED", keyId, "SUCCESS",
                "A new RS256 signing key was activated; previous public keys remain published");
        return keyId;
    }

    private AuthorizationResponse issueAuthorizationCode(AuthenticatedIdentity identity,
                                                          PendingAuthorization pending) {
        String code = randomToken();
        authorizationCodes.put(sha256(code), new AuthorizationCode(identity, pending));
        auditService.logTransaction(identity.username(), "AUTHORIZATION_CODE_ISSUED", CLIENT_ID,
                "SUCCESS", "Authorization code issued using PKCE S256");
        return AuthorizationResponse.authorized(code, pending.state(), pending.redirectUri());
    }

    private TokenResponse exchangeAuthorizationCode(TokenRequest request) {
        if (request.code() == null || request.redirect_uri() == null ||
                registeredRedirect(request.redirect_uri()) == null) {
            throw badRequest("Invalid authorization code request");
        }
        if (request.code_verifier() == null || !CODE_VERIFIER.matcher(request.code_verifier()).matches()) {
            throw badRequest("Invalid code_verifier");
        }
        String codeHash = sha256(request.code());
        AuthorizationCode authorizationCode = authorizationCodes.get(codeHash);
        if (authorizationCode == null || authorizationCode.pending().expiresAt().isBefore(Instant.now())) {
            authorizationCodes.remove(codeHash);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Authorization code is invalid or expired");
        }
        PendingAuthorization pending = authorizationCode.pending();
        if (!pending.clientId().equals(request.client_id()) ||
                !pending.redirectUri().equals(request.redirect_uri()) ||
                !constantTimeEquals(pending.codeChallenge(), codeChallenge(request.code_verifier()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Authorization code validation failed");
        }
        if (!authorizationCodes.remove(codeHash, authorizationCode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Authorization code has already been used");
        }
        return issueTokens(authorizationCode.identity(), pending.nonce(), null, pending.scope());
    }

    private TokenResponse refresh(TokenRequest request) {
        if (request.refresh_token() == null || request.refresh_token().isBlank()) {
            throw badRequest("refresh_token is required");
        }
        MockRefreshToken token = refreshTokenRepository.findById(sha256(request.refresh_token()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid refresh token"));
        if (!token.isActiveAt(Instant.now()) || !sessionService.isActive(token.getSessionId(), token.getUsername())) {
            if (token.getRevokedAt() != null) {
                revokeRefreshToken(token);
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid refresh token");
        }
        MockUser user = userRepository.findById(token.getUsername())
                .filter(MockUser::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid refresh token"));
        Instant revokedAt = Instant.now();
        if (refreshTokenRepository.revokeIfActive(token.getTokenHash(), revokedAt) != 1) {
            revokeRefreshToken(token);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid refresh token");
        }
        token.setRevokedAt(revokedAt);
        refreshTokenRepository.save(token);
        return issueTokens(identity(user, token.isMfaAuthenticated()), null, token.getSessionId(), token.getScope());
    }

    private TokenResponse issueTokens(AuthenticatedIdentity identity, String nonce, String existingSessionId,
                                      String scope) {
        Instant now = Instant.now();
        MockSession session;
        if (existingSessionId == null) {
            session = sessionService.create(identity.username(), now.plusSeconds(SESSION_SECONDS));
        } else {
            session = sessionService.findById(existingSessionId);
            if (session == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Session is no longer available");
            }
        }
        String accessToken = tokenGenerator.generateToken(identity.username(), List.of(identity.role()),
                identity.department(), identity.mfaAuthenticated(), session, scope);
        String refreshToken = randomToken();
        refreshTokenRepository.save(new MockRefreshToken(sha256(refreshToken), identity.username(),
                session.getId(), now.plusSeconds(SESSION_SECONDS), identity.mfaAuthenticated(), scope));
        String idToken = nonce == null ? null : tokenGenerator.generateIdToken(
                identity.username(), CLIENT_ID, nonce, identity.department(),
                List.of(identity.role()), identity.mfaAuthenticated(), now.toEpochMilli(), scope);
        auditService.logTransaction(identity.username(), "TOKEN_ISSUED", session.getId(), "SUCCESS",
                nonce == null ? "Access and rotated refresh tokens issued" : "OIDC tokens issued");
        return TokenResponse.access(accessToken, refreshToken, idToken, scope);
    }

    private void revokeRefreshToken(MockRefreshToken token) {
        token.setRevokedAt(Instant.now());
        refreshTokenRepository.save(token);
        sessionService.revoke(token.getSessionId());
        refreshTokenRepository.findAll().stream()
                .filter(other -> other.getSessionId().equals(token.getSessionId()) && other.getRevokedAt() == null)
                .forEach(other -> {
                    other.setRevokedAt(Instant.now());
                    refreshTokenRepository.save(other);
                });
    }

    private void validateAuthorizationRequest(AuthorizationRequest request) {
        if (request == null || !"code".equals(request.response_type())) {
            throw badRequest("response_type must be code");
        }
        validateClient(request.client_id());
        if (registeredRedirect(request.redirect_uri()) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unregistered redirect_uri");
        }
        if (request.scope() == null || request.scope().isBlank()) {
            throw badRequest("Supported scopes are openid, profile, and email");
        }
        List<String> scopes = List.of(request.scope().trim().split("\\s+"));
        if (!scopes.contains("openid") ||
                !Set.of("openid", "profile", "email", "accounts:read", "transfers:read",
                        "transfers:create", "transfers:approve").containsAll(scopes)) {
            throw badRequest("Unsupported authorization scope");
        }
        require(request.state(), "state");
        require(request.nonce(), "nonce");
        if (!"S256".equals(request.code_challenge_method()) ||
                request.code_challenge() == null || !CODE_CHALLENGE.matcher(request.code_challenge()).matches()) {
            throw badRequest("PKCE S256 code_challenge is required");
        }
    }

    private static String registeredRedirect(String redirectUri) {
        if ("http://localhost:5173/auth/callback".equals(redirectUri) ||
                "http://127.0.0.1:5173/auth/callback".equals(redirectUri)) {
            return redirectUri;
        }
        return null;
    }

    private static void validateClient(String clientId) {
        if (!CLIENT_ID.equals(clientId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown client_id");
        }
    }

    private void pruneExpired() {
        Instant now = Instant.now();
        pendingMfa.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
        authorizationCodes.entrySet().removeIf(entry -> entry.getValue().pending().expiresAt().isBefore(now));
    }

    private static AuthenticatedIdentity identity(MockUser user, boolean mfaAuthenticated) {
        return new AuthenticatedIdentity(user.getUsername(), "ROLE_" + user.getRole(),
                user.getDepartment(), mfaAuthenticated);
    }

    private static String codeChallenge(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is required for PKCE", exception);
        }
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is required for token hashing", exception);
        }
    }

    private static boolean constantTimeEquals(String left, String right) {
        return MessageDigest.isEqual(left.getBytes(StandardCharsets.US_ASCII),
                right.getBytes(StandardCharsets.US_ASCII));
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw badRequest(name + " is required");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private record PendingAuthorization(String clientId, String redirectUri, String scope, String state,
                                        String nonce, String codeChallenge, Instant expiresAt) {
    }

    private record AuthorizationCode(AuthenticatedIdentity identity, PendingAuthorization pending) {
    }
}
