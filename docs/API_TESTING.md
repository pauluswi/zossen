# API Testing

Run `./demo.sh`, then use the local mock identity provider to obtain a bearer token. All accounts are synthetic and use the demo password `DemoPass123!`.

## Login without MFA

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

Accounts, password hashes, failed-login counters, and sessions are stored in the local H2 file database at `~/.cache/zossen/zossen.mv.db`. MFA challenges and audit events are in memory. This is a development showcase, not a production identity provider.
