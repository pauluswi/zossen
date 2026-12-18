# Authentication Flow

```text
[Backoffice UI]
      |
      | 1. Username + password
      v
[Local Mock IdP] ---- BCrypt password verification
      |
      +---- MFA-enabled user? ---- short-lived challenge + local demo OTP
      |                                      |
      |                                OTP verification
      v
Signed JWT + persisted session (jti)
      |
      | 2. Bearer token
      v
[Spring Security Resource Server]
      |
      | 3. Verify signature, issuer, expiration,
      |    and active server-side session
      v
[Z-Trust API Gateway]
      |
      | 4. Enforce role policy and audit decision
      v
[Secure Transaction Service] ---> [Mock Core Banking]
```

Logout and administrator session revocation invalidate the backing session, so the token is rejected on its next protected request. Seeded users share the local demo password `DemoPass123!`: alice (teller), bob (supervisor, MFA), charlie (auditor), david (admin, MFA), and eve (fraud analyst).

MFA challenges and audit events are in memory. Users and sessions are persisted in local H2 storage. Signing keys are regenerated when the application restarts, invalidating previously issued JWTs.
