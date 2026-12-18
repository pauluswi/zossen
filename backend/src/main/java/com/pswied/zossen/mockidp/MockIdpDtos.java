package com.pswied.zossen.mockidp;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pswied.zossen.mockidp.session.MockSession;
import com.pswied.zossen.mockidp.user.MockUser;

import java.time.Instant;

public final class MockIdpDtos {

    private MockIdpDtos() {
    }

    public record LoginRequest(String username, String password) {
    }

    public record MfaVerificationRequest(String challengeId, String otp) {
    }

    public record UserRequest(String username, String password, String role, String department,
                              boolean active, boolean mfaEnabled) {
    }

    public record UserUpdateRequest(String role, String department, boolean active, boolean mfaEnabled) {
    }

    public record PasswordUpdateRequest(String password) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AuthenticationResponse(String status, String access_token, String token_type,
                                         long expires_in, String session_id, String challenge_id,
                                         String demo_otp, String message) {
        public static AuthenticationResponse mfaRequired(String challengeId, String demoOtp) {
            return new AuthenticationResponse(
                    "MFA_REQUIRED", null, null, 0, null, challengeId, demoOtp,
                    "Enter the one-time code shown for this local demo.");
        }

        public static AuthenticationResponse authenticated(String token, String sessionId) {
            return new AuthenticationResponse(
                    "AUTHENTICATED", token, "Bearer", 3600, sessionId, null, null, null);
        }
    }

    public record UserResponse(String username, String role, String department, boolean active,
                               boolean mfaEnabled, int failedLoginAttempts, Instant lockedUntil,
                               Instant createdAt) {
        public static UserResponse from(MockUser user) {
            return new UserResponse(user.getUsername(), user.getRole(), user.getDepartment(),
                    user.isActive(), user.isMfaEnabled(), user.getFailedLoginAttempts(),
                    user.getLockedUntil(), user.getCreatedAt());
        }
    }

    public record SessionResponse(String id, String username, Instant createdAt, Instant expiresAt,
                                  Instant revokedAt, boolean active) {
        public static SessionResponse from(MockSession session) {
            return new SessionResponse(session.getId(), session.getUsername(), session.getCreatedAt(),
                    session.getExpiresAt(), session.getRevokedAt(), session.isActiveAt(Instant.now()));
        }
    }
}
