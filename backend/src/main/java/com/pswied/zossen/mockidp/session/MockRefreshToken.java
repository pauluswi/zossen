package com.pswied.zossen.mockidp.session;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "mock_refresh_tokens")
public class MockRefreshToken {

    @Id
    private String tokenHash;

    private String username;

    private String sessionId;

    private Instant expiresAt;

    private Instant revokedAt;

    private boolean mfaAuthenticated;

    private String scope;

    protected MockRefreshToken() {
    }

    public MockRefreshToken(String tokenHash, String username, String sessionId, Instant expiresAt,
                            boolean mfaAuthenticated, String scope) {
        this.tokenHash = tokenHash;
        this.username = username;
        this.sessionId = sessionId;
        this.expiresAt = expiresAt;
        this.mfaAuthenticated = mfaAuthenticated;
        this.scope = scope;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public String getUsername() {
        return username;
    }

    public String getSessionId() {
        return sessionId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public boolean isMfaAuthenticated() {
        return mfaAuthenticated;
    }

    public String getScope() {
        return scope;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public boolean isActiveAt(Instant instant) {
        return revokedAt == null && expiresAt.isAfter(instant);
    }
}
