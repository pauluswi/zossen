package com.pswied.zossen.mockidp;

import com.pswied.zossen.mockidp.jwt.JwtTokenGenerator;
import com.pswied.zossen.mockidp.session.MockSession;
import com.pswied.zossen.mockidp.session.MockSessionService;
import com.pswied.zossen.mockidp.user.MockUser;
import com.pswied.zossen.mockidp.user.MockUserRepository;
import com.pswied.zossen.ztrust.audit.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static com.pswied.zossen.mockidp.MockIdpDtos.*;

@Service
public class MockIdpService {

    private static final int MAX_FAILED_LOGINS = 5;
    private static final int MAX_MFA_ATTEMPTS = 5;
    private static final long SESSION_SECONDS = 3600;
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Z][A-Z0-9_]{1,63}");

    private final MockUserRepository userRepository;
    private final MockSessionService sessionService;
    private final JwtTokenGenerator tokenGenerator;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, MfaChallenge> challenges = new ConcurrentHashMap<>();
    private final String dummyPasswordHash;

    public MockIdpService(MockUserRepository userRepository, MockSessionService sessionService,
                          JwtTokenGenerator tokenGenerator, PasswordEncoder passwordEncoder,
                          AuditService auditService) {
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.tokenGenerator = tokenGenerator;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthenticationResponse login(String username, String password) {
        requireText(username, "Username");
        requireText(password, "Password");

        MockUser user = userRepository.findById(username).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, dummyPasswordHash);
            auditService.logSecurityEvent(username, "AUTHENTICATION_FAILURE", "Invalid credentials");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable");
        }

        Instant now = Instant.now();
        if (!user.isActive()) {
            auditService.logSecurityEvent(username, "AUTHENTICATION_FAILURE", "Inactive account login rejected");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable");
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "Account is temporarily locked");
        }
        if (user.getLockedUntil() != null) {
            user.setLockedUntil(null);
            user.setFailedLoginAttempts(0);
        }
        if (!passwordMatches(password, user)) {
            recordFailedLogin(user);
            auditService.logSecurityEvent(username, "AUTHENTICATION_FAILURE", "Password verification failed");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable");
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);
        if (user.isMfaEnabled()) {
            MfaChallenge challenge = createMfaChallenge(username, now);
            auditService.logTransaction(username, "MFA_CHALLENGE", "N/A", "SUCCESS",
                    "Password accepted; simulated MFA challenge issued");
            return AuthenticationResponse.mfaRequired(challenge.challengeId(), challenge.otp());
        }

        return issueToken(user, false);
    }

    public boolean verifyCredentialsForSimulation(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return false;
        }
        MockUser user = userRepository.findById(username).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, dummyPasswordHash);
            return false;
        }
        Instant now = Instant.now();
        return user.isActive() && (user.getLockedUntil() == null || !user.getLockedUntil().isAfter(now)) &&
                passwordMatches(password, user);
    }

    public AuthenticationResponse simulateLogin(String username, String password) {
        if (!verifyCredentialsForSimulation(username, password)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Simulation credentials were rejected");
        }
        MockUser user = userRepository.findById(username).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Simulation identity is unavailable"));
        if (user.isMfaEnabled()) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                    "This simulation identity requires MFA");
        }
        return issueToken(user, false);
    }

    @Transactional
    public AuthenticationResponse verifyMfa(String challengeId, String otp) {
        requireText(challengeId, "Challenge ID");
        requireText(otp, "One-time code");
        MfaChallenge challenge = validateMfaChallenge(challengeId, otp);

        challenges.remove(challengeId);
        MockUser user = userRepository.findById(challenge.username())
                .filter(MockUser::isActive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable"));
        return issueToken(user, true);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthorizationAuthentication beginAuthorization(String username, String password) {
        requireText(username, "Username");
        requireText(password, "Password");
        MockUser user = userRepository.findById(username).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, dummyPasswordHash);
            auditService.logSecurityEvent(username, "AUTHENTICATION_FAILURE", "Invalid authorization credentials");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable");
        }
        Instant now = Instant.now();
        if (!user.isActive()) {
            auditService.logSecurityEvent(username, "AUTHENTICATION_FAILURE", "Inactive account login rejected");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable");
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.LOCKED, "Account is temporarily locked");
        }
        if (!passwordMatches(password, user)) {
            recordFailedLogin(user);
            auditService.logSecurityEvent(username, "AUTHENTICATION_FAILURE", "Authorization password verification failed");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable");
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);
        if (user.isMfaEnabled()) {
            MfaChallenge challenge = createMfaChallenge(username, now);
            return new AuthorizationAuthentication(null, challenge.challengeId(), challenge.otp());
        }
        return new AuthorizationAuthentication(identity(user, false), null, null);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthenticatedIdentity verifyAuthorizationMfa(String challengeId, String otp) {
        MfaChallenge challenge = validateMfaChallenge(challengeId, otp);
        challenges.remove(challengeId);
        MockUser user = userRepository.findById(challenge.username())
                .filter(MockUser::isActive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Invalid credentials or account unavailable"));
        return identity(user, true);
    }

    @Transactional
    public void logout(String sessionId, String username) {
        if (!sessionService.belongsTo(sessionId, username) || !sessionService.revoke(sessionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found");
        }
        auditService.logTransaction(username, "LOGOUT", sessionId, "SUCCESS", "Session revoked");
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers(String actor) {
        auditService.logTransaction(actor, "USERS_VIEWED", "N/A", "SUCCESS",
                "Administrator viewed synthetic user directory");
        return userRepository.findAll().stream()
                .sorted(Comparator.comparing(MockUser::getUsername))
                .map(UserResponse::from)
                .toList();
    }

    @Transactional
    public UserResponse createUser(UserRequest request, String actor) {
        requireText(request.username(), "Username");
        validatePassword(request.password());
        validateIdentifier(request.role(), "Role");
        validateIdentifier(request.department(), "Department");
        if (userRepository.existsById(request.username())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already exists");
        }
        MockUser user = new MockUser(request.username(), passwordEncoder.encode(request.password()),
                request.role(), request.department(), request.mfaEnabled(), Instant.now());
        user.setActive(request.active());
        MockUser savedUser = userRepository.save(user);
        auditService.logTransaction(actor, "USER_CREATED", savedUser.getUsername(), "SUCCESS",
                "Created synthetic user with role " + savedUser.getRole());
        return UserResponse.from(savedUser);
    }

    @Transactional
    public UserResponse updateUser(String username, UserUpdateRequest request, String actor) {
        validateIdentifier(request.role(), "Role");
        validateIdentifier(request.department(), "Department");
        MockUser user = findUser(username);
        user.setRole(request.role());
        user.setDepartment(request.department());
        user.setActive(request.active());
        user.setMfaEnabled(request.mfaEnabled());
        revokeUserSessions(username);
        MockUser savedUser = userRepository.save(user);
        auditService.logTransaction(actor, "USER_UPDATED", username, "SUCCESS",
                "Updated role, department, account status, or MFA configuration");
        return UserResponse.from(savedUser);
    }

    @Transactional
    public UserResponse updatePassword(String username, PasswordUpdateRequest request, String actor) {
        validatePassword(request.password());
        MockUser user = findUser(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        sessionService.findByUsername(username).stream()
                .filter(session -> session.getRevokedAt() == null)
                .forEach(session -> sessionService.revoke(session.getId()));
        MockUser savedUser = userRepository.save(user);
        auditService.logTransaction(actor, "PASSWORD_UPDATED", username, "SUCCESS",
                "Administrator reset the user's password; sessions were revoked");
        return UserResponse.from(savedUser);
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> listSessions(String actor) {
        auditService.logTransaction(actor, "SESSIONS_VIEWED", "N/A", "SUCCESS",
                "Administrator viewed active and historical sessions");
        return sessionService.findAll().stream()
                .sorted(Comparator.comparing(MockSession::getCreatedAt).reversed())
                .map(SessionResponse::from)
                .toList();
    }

    @Transactional
    public void revokeSession(String sessionId, String actor) {
        if (!sessionService.revoke(sessionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found");
        }
        auditService.logTransaction(actor, "SESSION_REVOKED", sessionId, "SUCCESS",
                "Administrator revoked a user session");
    }

    private AuthenticationResponse issueToken(MockUser user, boolean mfaAuthenticated) {
        Instant expiresAt = Instant.now().plusSeconds(SESSION_SECONDS);
        MockSession session = sessionService.create(user.getUsername(), expiresAt);
        String role = "ROLE_" + user.getRole();
        String token = tokenGenerator.generateToken(user.getUsername(), List.of(role),
                user.getDepartment(), mfaAuthenticated, session);
        auditService.logTransaction(user.getUsername(), "AUTHENTICATION_SUCCESS", session.getId(),
                "SUCCESS", mfaAuthenticated ? "Password and simulated OTP verified" : "Password verified");
        return AuthenticationResponse.authenticated(token, session.getId());
    }

    private MfaChallenge createMfaChallenge(String username, Instant now) {
        challenges.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
        String challengeId = UUID.randomUUID().toString();
        String otp = String.format("%06d", secureRandom.nextInt(1_000_000));
        MfaChallenge challenge = new MfaChallenge(username, otp, now.plus(5, ChronoUnit.MINUTES));
        challenges.put(challengeId, challenge);
        return new MfaChallenge(username, otp, challenge.expiresAt(), 0, challengeId);
    }

    private MfaChallenge validateMfaChallenge(String challengeId, String otp) {
        requireText(challengeId, "Challenge ID");
        requireText(otp, "One-time code");
        MfaChallenge challenge = challenges.get(challengeId);
        if (challenge == null || challenge.expiresAt().isBefore(Instant.now())) {
            challenges.remove(challengeId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "MFA challenge is invalid or expired");
        }
        if (!challenge.otp().equals(otp)) {
            int attempts = challenge.failedAttempts() + 1;
            if (attempts >= MAX_MFA_ATTEMPTS) {
                challenges.remove(challengeId);
            } else {
                challenges.put(challengeId,
                        new MfaChallenge(challenge.username(), challenge.otp(), challenge.expiresAt(), attempts,
                                challenge.challengeId()));
            }
            auditService.logSecurityEvent(challenge.username(), "MFA_FAILURE", "One-time code verification failed");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid one-time code");
        }
        return challenge;
    }

    private static AuthenticatedIdentity identity(MockUser user, boolean mfaAuthenticated) {
        return new AuthenticatedIdentity(user.getUsername(), "ROLE_" + user.getRole(),
                user.getDepartment(), mfaAuthenticated);
    }

    private void recordFailedLogin(MockUser user) {
        int failures = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(failures);
        if (failures >= MAX_FAILED_LOGINS) {
            user.setLockedUntil(Instant.now().plus(15, ChronoUnit.MINUTES));
            revokeUserSessions(user.getUsername());
        }
        userRepository.save(user);
    }

    private boolean passwordMatches(String password, MockUser user) {
        return passwordEncoder.matches(password, user.getPasswordHash());
    }

    private void revokeUserSessions(String username) {
        sessionService.findByUsername(username).stream()
                .filter(session -> session.getRevokedAt() == null)
                .forEach(session -> sessionService.revoke(session.getId()));
    }

    private MockUser findUser(String username) {
        return userRepository.findById(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private static void validatePassword(String password) {
        requireText(password, "Password");
        if (password.length() < 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 12 characters");
        }
    }

    private static void validateIdentifier(String value, String label) {
        requireText(value, label);
        if (!IDENTIFIER.matcher(value).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    label + " must use uppercase letters, digits, or underscores");
        }
    }

    private static void requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " is required");
        }
    }

    public record AuthenticatedIdentity(String username, String role, String department,
                                        boolean mfaAuthenticated) {
    }

    public record AuthorizationAuthentication(AuthenticatedIdentity identity, String challengeId, String demoOtp) {
        public boolean requiresMfa() {
            return identity == null;
        }
    }

    private record MfaChallenge(String username, String otp, Instant expiresAt, int failedAttempts,
                                String challengeId) {
        private MfaChallenge(String username, String otp, Instant expiresAt) {
            this(username, otp, expiresAt, 0, UUID.randomUUID().toString());
        }
    }
}
