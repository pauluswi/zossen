# API Testing

Run `./demo.sh`, then use the local mock identity provider to obtain a bearer token. All accounts are synthetic and use the demo password `DemoPass123!`.

## OAuth2/OIDC authorization code with PKCE

The UI uses this local simulation of the authorization-code flow. Discovery and JWKS are public:

```sh
curl -s http://localhost:8080/.well-known/openid-configuration | jq
curl -s http://localhost:8080/oauth2/jwks | jq
```

`POST /oauth2/authorize` accepts the registered client (`zossen-ui`), exact local redirect URI (`http://localhost:5173/auth/callback` or `http://127.0.0.1:5173/auth/callback`), `response_type=code`, scopes containing `openid`, `state`, `nonce`, an S256 challenge, and mock username/password. It returns an authorization code in JSON rather than redirecting. MFA-enabled accounts first receive an `MFA_REQUIRED` response; submit its `challenge_id` and `demo_otp` to `POST /oauth2/authorize/mfa`. Exchange the returned code once at `POST /oauth2/token` with `grant_type=authorization_code`, client ID, redirect URI, and original PKCE `code_verifier`. The response contains an RS256 access token, ID token, and opaque refresh token. Refresh-token grants rotate the token; reusing a rotated token revokes the associated session. `POST /oauth2/revoke` accepts either token and invalidates the associated session. `GET /userinfo` requires a valid access token.

The signing-key administration endpoint is `POST /oauth2/admin/keys/rotate` and requires a bank administrator. Public keys, including prior keys needed to verify unexpired JWTs, are exposed from JWKS.

## Transaction policy decisions

Transaction approvals pass through the local policy decision engine. It checks the `transfers:approve` access-token scope, role permission, transfer ownership, department, risk/value, and the token's authentication methods. The seeded transfer records are synthetic. Approving your own transfer is denied; non-admin users must match the transfer department; high-risk or at-least-€10,000 transfers require simulated MFA.

Example outcomes from `POST /backoffice/approve?transactionId=...`:

| Scenario | Example request identity / transfer | Response |
|---|---|---|
| Permitted approval | Alice / `024142000003` | `200`, `decision: ALLOW` |
| Own-transfer approval | Alice / `025093000001` | `403`, `decision: DENY`, `reason: SEGREGATION_OF_DUTIES_VIOLATION` |
| Department mismatch | Alice / `025101500002` | `403`, `decision: DENY`, `reason: DEPARTMENT_MISMATCH` |
| High-value transfer without MFA | Alice / `023113000006` | `428`, `decision: STEP_UP`, `reason: MFA_REQUIRED` |
| Missing access scope | Teller token without `transfers:approve` | `403`, `decision: DENY`, `reason: SCOPE_NOT_GRANTED` |

Decision responses include the subject, resource, reason, and policy name. Each decision is written to the audit stream before execution or rejection. An `ALLOW` permits the mock approval service to run; `STEP_UP` requires a new MFA-authenticated session before retrying.

## Mock banking APIs

The banking API uses synthetic accounts and in-memory transfer state. Account balances and transfers reset when the backend restarts. Protected endpoints require the corresponding access-token scope and RBAC permission; resource reads and actions are further checked against owner, department, and transfer policy.

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/accounts` | List accounts owned by the authenticated user |
| `GET` | `/api/accounts/{accountId}` | Read an account (owner only) |
| `GET` | `/api/transfers` | List pending transfers owned by the user or visible to their department |
| `POST` | `/api/transfers` | Create a transfer from an owned account |
| `GET` | `/api/transfers/{transferId}` | Read a transfer subject to policy |
| `POST` | `/api/transfers/{transferId}/approve` | Approve a pending transfer |
| `POST` | `/api/transfers/{transferId}/reject` | Reject a pending transfer with a reason |

Alice's mock account can be used to create a transfer:

```sh
TOKEN=$(curl -fsS -X POST http://localhost:8080/mock-idp/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice","password":"DemoPass123!"}' | jq -r .access_token)

curl -fsS http://localhost:8080/api/accounts \
  -H "Authorization: Bearer $TOKEN" | jq

curl -i -X POST http://localhost:8080/api/transfers \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"sourceAccountId":"ACC-ALICE-001","destinationAccountId":"ACC-BOB-001","amount":125.50,"description":"Demo transfer"}'
```

Use the returned transfer `id` to read, approve, or reject it. Approving a newly created account-to-account transfer moves the amount between synthetic balances; the seeded showcase transfers have no linked accounts and therefore do not change balances. Rejection requires a JSON body such as `{"reason":"Supporting documentation is missing"}` and does not change balances. The Approvals screen uses these API endpoints rather than browser-only mock state.

## Local certificate authority and mTLS

The backend creates a local CA and service certificates in `~/.cache/zossen/certificates` on first startup. The keystores are local-only and permission-restricted. The HTTP API on port `8080` administers the registry (admin bearer token required); the separate mTLS listener binds only to loopback on port `8443`.

The registry routes support listing/details, issuing a certificate, rotation, and revocation:

```text
GET  /service-identity/admin/certificates
GET  /service-identity/admin/certificates/{serialNumber}
GET  /service-identity/admin/ca
POST /service-identity/admin/certificates/{serviceName}
POST /service-identity/admin/certificates/{serviceName}/rotate
POST /service-identity/admin/certificates/{serialNumber}/revoke
```

Only `payment-service`, `account-service`, `fraud-service`, and `audit-service` identities may receive client certificates. Issue and rotation requests accept `{"validityDays":365}`; revocation requires a reason. The actual TLS handshake validates the local CA chain, certificate validity, registered subject identity, and current revocation status. A trusted payment-service certificate can call the TLS-only endpoint:

```sh
curl --cacert "$HOME/.cache/zossen/certificates/ca.pem" \
  --cert-type P12 \
  --cert "$HOME/.cache/zossen/certificates/payment-service-1.p12:zossen-demo-only" \
  https://localhost:8443/identity
```

The endpoint returns `ALLOW` and the authenticated certificate identity. On a fresh certificate directory the initial payment-service keystore is `payment-service-1.p12`; each rotation increments that generation number. A request without a client certificate, or with an untrusted, expired, revoked, or superseded certificate, fails during the TLS handshake. Rotating a service identity supersedes its earlier certificate. The keystore password is configurable with `zossen.certificates.store-password`; the default is for this local demo only.

## Security dashboard and audit operations

The administrator dashboard is available in the UI when signed in as David, and is backed by `GET /security-operations/admin/dashboard` (administrator token required). Request counters represent gateway policy decisions; session, certificate, failed-authentication, and risk counts use the current local state.

The dashboard's **Policies**, **Users & sessions**, and **Certificates** tabs use administrator-only endpoints:

```text
GET    /security-operations/admin/policies
PUT    /security-operations/admin/policies/{policyName}
POST   /security-operations/admin/policies/simulate
GET    /security-operations/admin/policies/decisions
GET    /mock-idp/admin/users
POST   /mock-idp/admin/users
PUT    /mock-idp/admin/users/{username}
GET    /mock-idp/admin/sessions
PATCH  /mock-idp/admin/sessions/{sessionId}/revoke
GET    /service-identity/admin/certificates
POST   /service-identity/admin/certificates/{serviceName}/rotate
POST   /service-identity/admin/certificates/{serialNumber}/revoke
```

Policy configuration is held in the local runtime and resets on backend restart. Transfer MFA thresholds can be adjusted; disabling a policy fails closed. Simulations use the same policy decision engine as banking requests and are recorded in the policy decision history.

The **Simulation lab** tab is backed by administrator-only fixed local scenarios:

```text
GET  /security-operations/admin/simulations
POST /security-operations/admin/simulations/{scenarioId}/run
```

The catalog covers successful and rejected credentials; valid, expired, tampered, revoked,
wrong-issuer, and wrong-audience JWTs; approval allow, deny, and MFA step-up decisions; and trusted,
unknown-CA, expired, revoked, and identity-mismatched client certificates. Simulations invoke the
local credential verifier, JWT decoder, policy engine, or loopback mTLS listener; they do not accept
arbitrary URLs or contact external systems. Invalid-credential runs do not increment lockout
counters. Authentication and token scenarios use the seeded `simulation-user` identity; certificate
scenarios use temporary local keystores which are removed after the handshake.

Each run reports the selected identity and operation, authentication and authorization outcomes,
policy and final decisions, HTTP/TLS result, explanation, audit-event ID, and correlation ID. For
example:

```sh
curl -s -X POST http://localhost:8080/security-operations/admin/simulations/token-expired/run \
  -H "Authorization: Bearer $TOKEN" | jq
```

Every HTTP request receives an `X-Correlation-ID` response header. A valid caller-provided ID containing up to 128 letters, digits, `.`, `_`, `:`, or `-` is preserved; otherwise the server generates one. Audit events record the request ID, and the ID participates in each event's hash.

Audit records and chain verification require an auditor or administrator bearer token. They support optional filters:

```sh
curl -sG http://localhost:8080/ztrust/audit/logs \
  -H "Authorization: Bearer $TOKEN" \
  --data-urlencode "actor=alice" \
  --data-urlencode "correlationId=$CORRELATION_ID" | jq

curl -s http://localhost:8080/ztrust/audit/verify \
  -H "Authorization: Bearer $TOKEN" | jq
```

The Audit Trail screen supports actor, risk, and correlation-ID filtering and reports the live result of hash-chain verification rather than assuming integrity.

## Legacy direct login

Charlie (auditor) authenticates with a password and immediately receives a token:

```sh
TOKEN=$(curl -fsS -X POST http://localhost:8080/mock-idp/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"charlie","password":"DemoPass123!"}' | jq -r .access_token)
```

Use the token with a protected API:

```sh
curl -i http://localhost:8080/ztrust/audit/logs \
  -H "Authorization: Bearer $TOKEN"
```

## Login with simulated MFA

Bob (supervisor) and David (administrator) require an OTP. In this local mock, the first response includes `demo_otp` so the flow can be completed without an external authenticator:

```sh
CHALLENGE=$(curl -fsS -X POST http://localhost:8080/mock-idp/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"bob","password":"DemoPass123!"}')
CHALLENGE_ID=$(printf '%s' "$CHALLENGE" | jq -r .challenge_id)
OTP=$(printf '%s' "$CHALLENGE" | jq -r .demo_otp)

TOKEN=$(curl -fsS -X POST http://localhost:8080/mock-idp/mfa/verify \
  -H 'Content-Type: application/json' \
  -d "{\"challengeId\":\"$CHALLENGE_ID\",\"otp\":\"$OTP\"}" | jq -r .access_token)
```

Approve a transaction:

```sh
curl -i -X POST \
  "http://localhost:8080/backoffice/approve?transactionId=025093000001" \
  -H "Authorization: Bearer $TOKEN"
```

## Logout and user administration

Logout revokes the token's server-side session; subsequent requests with that JWT receive `401`:

```sh
curl -i -X POST http://localhost:8080/mock-idp/logout \
  -H "Authorization: Bearer $TOKEN"
```

User and session management endpoints require the `ROLE_BANK_ADMIN` authority:

```text
GET    /mock-idp/admin/users
POST   /mock-idp/admin/users
PUT    /mock-idp/admin/users/{username}
PATCH  /mock-idp/admin/users/{username}/password
GET    /mock-idp/admin/sessions
PATCH  /mock-idp/admin/sessions/{sessionId}/revoke
```

Accounts, password hashes, failed-login counters, sessions, and hash-chained audit events are stored in the local H2 file database at `~/.cache/zossen/zossen.mv.db`. Audit records are loaded in insertion order at startup so the chain continues across restarts. MFA challenges and authorization codes remain in memory. This is a development showcase, not a production identity provider.
