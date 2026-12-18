# Mock Identity Provider

The local Mock IdP demonstrates password verification, simulated MFA, a mock OAuth2/OIDC authorization-code flow with PKCE, JWT issuance, and server-side session management without a third-party identity service. It is intentionally a demonstration service, not a production IAM system.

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
| `GET` | `/.well-known/openid-configuration` | Public |
| `GET` | `/oauth2/jwks` | Public |
| `POST` | `/oauth2/authorize` | Public; mock credentials in JSON |
| `POST` | `/oauth2/authorize/mfa` | Public |
| `POST` | `/oauth2/token` | Public |
| `POST` | `/oauth2/revoke` | Public, client ID required |
| `GET` | `/userinfo` | Authenticated access token |
| `POST` | `/oauth2/admin/keys/rotate` | Administrator |

Login takes JSON with `username` and `password`. MFA-enabled accounts first receive an `MFA_REQUIRED` response with a short-lived challenge and local demo OTP. Successful verification issues a signed JWT carrying role, department, authentication method, and server-side session ID (`jti`).

JWT verification checks the RS256 signature, issuer, API audience, expiration, and active session on every protected request. Access tokens last 15 minutes. Opaque refresh tokens are stored as hashes in the local H2 database, rotated on use, and expire after 24 hours. Refresh-token reuse revokes the token family and session. Logout, administrator revocation, user deactivation, role updates, and password changes revoke active sessions. Sessions, accounts, and refresh-token state persist in `~/.cache/zossen/zossen.mv.db`; RSA signing keys persist in `~/.cache/zossen/keys`. MFA challenges, authorization codes, and audit events remain in memory and disappear on restart.

## Boundaries and limitations

- The mock authorize endpoint accepts credentials as JSON and responds with a code instead of using a browser redirect.
- The OTP is visible to the demo user and is not delivered out of band.
- The email claim is synthetic (`<username>@zossen.local`) and must not be treated as a real address.
- The OAuth2/OIDC endpoints support one local public client and exact localhost redirect URLs; they do not implement a general-purpose identity provider.
- Use only synthetic accounts and local development. Do not deploy this mock IdP as a real identity service.
