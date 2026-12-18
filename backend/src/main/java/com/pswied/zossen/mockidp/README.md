# Mock Identity Provider

The local Mock IdP demonstrates a password-based login, a simulated MFA step, JWT issuance, and server-side session management without a third-party identity service. It is intentionally a small demonstration service, not an OAuth2/OIDC provider or production IAM system.

## Synthetic accounts

All seeded users use the demo password `DemoPass123!`.

| Username | Role | Department | MFA |
|---|---|---|---|
| alice | `BANK_TELLER` | `BRANCH` | No |
| bob | `BANK_SUPERVISOR` | `OPERATIONS` | Yes |
| charlie | `BANK_AUDITOR` | `COMPLIANCE` | No |
| david | `BANK_ADMIN` | `IT_SECURITY` | Yes |
| eve | `FRAUD_ANALYST` | `RISK` | No |

Passwords are stored as BCrypt hashes. After five failed password attempts, the account is locked for 15 minutes. MFA codes expire after five minutes and are limited to five attempts. The OTP is returned in `demo_otp` because this is a local simulation; a real IdP would deliver it through a separate trusted channel.

## API

| Method | Endpoint | Access |
|---|---|---|
| `POST` | `/mock-idp/login` | Public |
| `POST` | `/mock-idp/mfa/verify` | Public |
| `POST` | `/mock-idp/logout` | Authenticated |
| `GET` | `/mock-idp/admin/users` | Administrator |
| `POST` | `/mock-idp/admin/users` | Administrator |
| `PUT` | `/mock-idp/admin/users/{username}` | Administrator |
| `PATCH` | `/mock-idp/admin/users/{username}/password` | Administrator |
| `GET` | `/mock-idp/admin/sessions` | Administrator |
| `PATCH` | `/mock-idp/admin/sessions/{sessionId}/revoke` | Administrator |

Login takes JSON with `username` and `password`. MFA-enabled accounts first receive an `MFA_REQUIRED` response with a short-lived challenge and local demo OTP. Successful verification issues a signed JWT carrying role, department, authentication method, and server-side session ID (`jti`).

JWT verification checks the signature, issuer, expiration, and active session on every protected request. Logout, administrator revocation, user deactivation, role updates, and password changes revoke active sessions. Sessions and account state persist in the local H2 file database at `~/.cache/zossen/zossen.mv.db`; MFA challenges remain in memory and disappear on restart.

## Boundaries and limitations

- The signing key is generated in memory at startup, so previously issued tokens become invalid after a restart.
- The OTP is visible to the demo user and is not delivered out of band.
- The access token is a local signed JWT, not a standards-based OAuth2/OIDC flow.
- Use only synthetic accounts and local development. Do not deploy this mock IdP as a real identity service.
