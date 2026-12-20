# Authentication Flow

```text
[Backoffice UI] -- username/password + PKCE S256 challenge --> [Local Mock IdP]
      |                                                         |
      |                     BCrypt verification + optional simulated MFA
      |                                                         |
      |<------ short-lived authorization code (JSON response) --|
      |                                                         |
      |----- code + PKCE verifier ----------------------------->|
      |<------ RS256 access token, ID token, refresh token ------|
      |                                                         |
      +-------------------- bearer access token ----------------+
                                                                v
[Spring Security Resource Server]
      |
      | Verify RS256 signature, issuer, audience, expiration,
      | and active server-side session
      v
[Z-Trust API Gateway]
      |
      | Enforce role policy and audit decision
      v
[Secure Transaction Service] ---> [Mock Core Banking]
```

The mock authorize endpoint accepts credentials as JSON and returns an authorization code instead of redirecting a browser; this keeps the demonstration local while exercising PKCE. Refresh tokens rotate on use, and detected reuse revokes the associated session and token family. Logout, token revocation, and administrator session revocation invalidate the backing session, so tokens are rejected on their next protected request.

Signing keys persist under `~/.cache/zossen/keys`; rotation publishes old public keys in JWKS so existing tokens remain verifiable until they expire. Users, sessions, refresh-token state, and hash-chained audit events persist in local H2 storage. Audit events are loaded in sequence order at startup and the chain continues from the last stored hash. MFA challenges and authorization codes remain in memory. Seeded users share the local demo password `DemoPass123!`: alice (teller), bob (supervisor, MFA), charlie (auditor), david (admin, MFA), eve (fraud analyst), and simulation-user (teller, dedicated to local security simulations).
