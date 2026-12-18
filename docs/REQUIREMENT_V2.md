# Zossen — Evolving Requirements

**Project:** Zossen Zero-Trust Banking Platform
**Document:** Evolving Requirements
**Version:** 1.0
**Status:** Proposed
**Architecture:** Mock-first, self-contained security reference implementation

---

## 1. Executive Summary

Zossen is an enterprise-oriented Zero Trust Banking Security Platform designed to demonstrate modern identity management, authentication, authorization, service identity, and security enforcement in a simulated banking environment.

The platform demonstrates how enterprise applications can establish trust dynamically rather than relying exclusively on network boundaries.

Zossen will evolve into an interactive security architecture reference implementation featuring:

- Mock Identity Provider (IdP).
- OAuth 2.0 and OpenID Connect (OIDC).
- JWT issuance and validation.
- Role-Based Access Control (RBAC).
- Attribute-Based Access Control (ABAC).
- Zero Trust Policy Enforcement.
- Mutual TLS (mTLS).
- Mock Certificate Authority.
- Banking API security.
- Tamper-evident audit logging.
- Security monitoring.
- Interactive Security Simulation Lab.

### 1.1 Development Philosophy

Zossen follows a mock-first development strategy.

The platform must operate independently without requiring external identity providers, enterprise PKI products, banking platforms, or commercial security services.

However, security mechanisms implemented inside Zossen must use genuine cryptographic and protocol operations wherever applicable.

| Component | Approach |
|---|---|
| Identity Provider | Mock implementation |
| User Directory | Synthetic users |
| OAuth2 | Local implementation |
| OIDC | Local implementation |
| JWT | Real cryptographic signing and validation |
| JWKS | Locally generated public keys |
| RBAC | Implemented locally |
| ABAC | Implemented locally |
| Policy Engine | Local Java implementation |
| Certificate Authority | Local mock CA with real certificates |
| mTLS | Real local TLS certificate verification |
| Banking APIs | Simulated services |
| Audit | Persistent, tamper-evident implementation |
| Monitoring | Local monitoring |

The objective is to demonstrate credible enterprise security architecture while keeping installation and demonstration simple.

---

## 2. Product Objectives

### 2.1 Primary Objectives

1. Demonstrate Zero Trust security principles in a banking environment.
2. Implement a simulated enterprise identity provider.
3. Demonstrate OAuth2 and OIDC authentication flows.
4. Implement centralized authorization and policy enforcement.
5. Demonstrate service-to-service authentication using mTLS.
6. Provide security monitoring and auditable access decisions.
7. Provide interactive security attack and defense simulations.
8. Document architectural decisions and security considerations.

### 2.2 Non-Objectives

Zossen is not intended to become:

- A production banking platform.
- A commercial IAM product.
- A replacement for Keycloak, Okta, or Microsoft Entra ID.
- An enterprise PKI management solution.
- A real payment processing platform.
- A production-grade Security Information and Event Management (SIEM) solution.

External platform integrations are optional future extensions, not development prerequisites.

---

## 3. Target Architecture

### 3.1 Logical Architecture

The platform consists of the following logical components:

1. Security Operations Console.
2. Mock Identity Provider.
3. Zero Trust Gateway.
4. Policy Decision Engine.
5. Mock Banking Services.
6. Certificate Authority and Registry.
7. Audit and Security Monitoring.
8. Security Simulation Lab.

### 3.2 Component Responsibilities

| Component | Responsibility |
|---|---|
| Security Console | Central administration and visualization |
| Identity Provider | Authentication and token issuance |
| Zero Trust Gateway | Policy enforcement and request interception |
| Policy Engine | Authorization decisions |
| Banking Services | Simulated banking operations |
| Certificate Authority | Certificate issuance and lifecycle |
| Audit Service | Security event recording |
| Monitoring Service | Security metrics and alerts |
| Simulation Lab | Interactive security scenarios |

### 3.3 Security Architecture Principles

The implementation must follow these principles:

- Never trust a request solely because it originates from an internal network.
- Authenticate every protected request.
- Authorize every protected operation.
- Apply least-privilege access.
- Verify service identities.
- Enforce contextual access policies.
- Record security-relevant decisions.
- Make access decisions explainable.
- Separate authentication, authorization, and policy enforcement responsibilities.

---

## 4. Functional Requirements

## 4.1 Module A — Mock Identity Provider

**Priority:** P0

The platform must provide a simulated identity provider supporting standardized authentication flows.

### A.1 User Management

The system must support:

- User registration through administrative functions.
- User activation and deactivation.
- Password management.
- Role assignment.
- Department assignment.
- User account status.
- MFA configuration.
- Session visibility.

Synthetic users:

| Username | Role | Department |
|---|---|---|
| alice | BANK_TELLER | BRANCH |
| bob | BANK_SUPERVISOR | OPERATIONS |
| charlie | BANK_AUDITOR | COMPLIANCE |
| david | BANK_ADMIN | IT_SECURITY |
| eve | FRAUD_ANALYST | RISK |

### A.2 Authentication

The system must support:

- Username/password authentication.
- Password hashing using a modern adaptive password hashing algorithm.
- Login failure tracking.
- Account lockout simulation.
- Logout.
- Session expiration.
- Simulated MFA using OTP.

### A.3 OAuth 2.0

Implement:

- Authorization Code Flow.
- PKCE using S256.
- Client registration.
- Client authentication where applicable.
- Access token issuance.
- Refresh token issuance.
- Token expiration.
- Token revocation.

### A.4 OpenID Connect

Implement:

- OIDC Discovery endpoint.
- ID Token issuance.
- UserInfo endpoint.
- JWKS endpoint.
- Issuer validation.
- Audience validation.
- Nonce validation.
- Authentication claims.

Example endpoints:

```http
GET /.well-known/openid-configuration
GET /oauth2/jwks
GET /userinfo
```

### A.5 JWT

Requirements:

- RS256 signing.
- Public/private RSA key management.
- JWT signature validation.
- Issuer validation.
- Audience validation.
- Expiration validation.
- Not-before validation.
- Key rotation using `kid`.
- Token revocation and introspection support.

JWT validation must be performed cryptographically, not through decoded claim inspection alone.

---

## 4.2 Module B — Zero Trust Gateway

**Priority:** P0

The gateway acts as the Policy Enforcement Point (PEP).

It must intercept protected requests before forwarding them to banking services.

### B.1 Authentication Enforcement

- Validate bearer tokens.
- Verify JWT signatures.
- Validate token expiration.
- Validate issuer and audience.
- Verify required claims.
- Reject revoked tokens.
- Reject invalid authentication contexts.

### B.2 Authorization Enforcement

- Evaluate user roles.
- Evaluate token scopes.
- Evaluate resource permissions.
- Evaluate contextual attributes.
- Evaluate transaction ownership.
- Evaluate segregation-of-duties restrictions.

### B.3 Request Security

- Correlation ID generation.
- Request replay protection.
- Request validation.
- Security headers.
- Rate limiting.
- Access decision logging.

### B.4 Access Decision

Every protected request must produce an explainable decision:

```json
{
  "decision": "DENY",
  "subject": "alice",
  "resource": "/transfers/TRX-1001/approve",
  "reason": "SEGREGATION_OF_DUTIES_VIOLATION",
  "policy": "TRANSFER_APPROVAL_POLICY"
}
```

---

## 4.3 Module C — Zero Trust Policy Engine

**Priority:** P0

The policy engine acts as the Policy Decision Point (PDP).

It evaluates access requests based on identity, permissions, resource attributes, and environmental context.

### C.1 RBAC

Support:

- Role definitions.
- Role assignments.
- Permission mapping.
- Resource-level authorization.
- Administrative role management.

### C.2 ABAC

Support contextual attributes:

| Attribute | Example |
|---|---|
| Department | OPERATIONS |
| Transaction amount | 50,000,000 |
| Transaction owner | alice |
| Branch | JAKARTA-001 |
| Device trust | TRUSTED |
| Authentication level | MFA |
| Risk score | HIGH |

### C.3 Policy Management

The system must support:

- Policy creation.
- Policy modification.
- Policy activation/deactivation.
- Policy simulation.
- Policy versioning.
- Policy evaluation history.

Policies should be configurable using structured JSON or YAML.

### C.4 Initial Security Policies

| Policy | Expected Decision |
|---|---|
| Teller views authorized account | ALLOW |
| Teller approves own transfer | DENY |
| Supervisor approves eligible transfer | ALLOW |
| Auditor modifies banking data | DENY |
| Admin views security audit | ALLOW |
| High-risk transfer without MFA | STEP_UP |
| Revoked user accesses banking API | DENY |

The engine must distinguish between ALLOW, DENY, and STEP_UP decisions.

---

## 4.4 Module D — Mock Certificate Authority and mTLS

**Priority:** P1

The platform must demonstrate service identity and mutual TLS authentication.

### D.1 Mock Certificate Authority

Implement:

- Local CA initialization.
- Certificate issuance.
- Certificate registry.
- Certificate expiration.
- Certificate revocation.
- Certificate status verification.
- Certificate rotation simulation.

Use locally generated X.509 certificates.

### D.2 Service Identity

Initial service identities:

| Service | Identity |
|---|---|
| Payment Service | payment-service |
| Account Service | account-service |
| Fraud Service | fraud-service |
| Audit Service | audit-service |

### D.3 mTLS Enforcement

The system must:

- Require client certificates on protected service endpoints.
- Validate certificate chains.
- Validate certificate validity periods.
- Verify certificate identity.
- Reject untrusted certificates.
- Reject revoked certificates.
- Support certificate rotation.

### D.4 Demonstration Scenarios

1. Trusted payment service connects successfully.
2. Unknown service attempts connection.
3. Expired certificate attempts connection.
4. Revoked certificate attempts connection.
5. Certificate rotation occurs.

Certificate trust must be enforced by actual TLS handshakes, not merely simulated through HTTP headers.

---

## 4.5 Module E — Mock Banking Services

**Priority:** P0

The platform must provide simulated banking APIs to demonstrate security enforcement.

### E.1 Account Management

- Account listing.
- Account detail retrieval.
- Customer account ownership.
- Account balance simulation.

### E.2 Transfer Management

- Transfer initiation.
- Transfer review.
- Transfer approval.
- Transfer rejection.
- Transfer status tracking.

### E.3 API Security

All protected banking APIs must be accessible through the Zero Trust Gateway.

Initial APIs:

```http
GET /api/accounts
GET /api/accounts/{id}

POST /api/transfers
GET /api/transfers/{id}

POST /api/transfers/{id}/approve
POST /api/transfers/{id}/reject
```

### E.4 Synthetic Data

All customer, account, and transaction records must be synthetic.

No real banking credentials, customer information, or transaction data may be used.

---

## 4.6 Module F — Security Operations Console

**Priority:** P1

Provide a centralized React-based administration console.

### F.1 Dashboard

Display:

- Total requests.
- Authorized requests.
- Denied requests.
- Active sessions.
- Failed authentication attempts.
- Active certificates.
- Expired certificates.
- High-risk events.

### F.2 Identity Management

- User listing.
- User details.
- Role management.
- Session management.
- Account activation/deactivation.

### F.3 Policy Management

- Policy listing.
- Policy details.
- Policy modification.
- Policy activation.
- Policy simulation.
- Policy decision history.

### F.4 Certificate Management

- Certificate listing.
- Certificate details.
- Certificate issuance.
- Certificate expiration.
- Certificate revocation.
- Service identity mapping.

### F.5 Audit Management

- Audit event listing.
- Event filtering.
- Event details.
- Correlation ID search.
- Audit chain verification.

---

## 4.7 Module G — Security Simulation Lab

**Priority:** P1

This module is a key differentiator of Zossen.

It must allow users to execute predefined security scenarios and observe the resulting security decisions.

### G.1 Authentication Scenarios

| Scenario | Expected Result |
|---|---|
| Valid login | SUCCESS |
| Invalid password | REJECTED |
| Expired JWT | HTTP 401 |
| Tampered JWT | HTTP 401 |
| Revoked JWT | HTTP 401 |
| Invalid issuer | HTTP 401 |
| Invalid audience | HTTP 401 |

### G.2 Authorization Scenarios

| Scenario | Expected Result |
|---|---|
| Valid role and scope | ALLOW |
| Missing permission | HTTP 403 |
| Unauthorized department | HTTP 403 |
| Teller approves own transaction | HTTP 403 |
| High-risk transaction without MFA | STEP_UP |

### G.3 Service Identity Scenarios

| Scenario | Expected Result |
|---|---|
| Trusted certificate | ALLOW |
| Unknown CA | TLS REJECTION |
| Expired certificate | TLS REJECTION |
| Revoked certificate | TLS REJECTION |
| Certificate identity mismatch | REJECTION |

### G.4 Security Simulation Interface

Each simulation must display:

1. Scenario description.
2. Selected identity.
3. Requested operation.
4. Authentication result.
5. Authorization evaluation.
6. Policy evaluation.
7. Final decision.
8. HTTP response or TLS result.
9. Corresponding audit event.

The simulation must execute actual application security logic rather than display hardcoded outcomes.

---

## 5. Audit and Security Monitoring

**Priority:** P1

### 5.1 Audit Events

Capture:

- Authentication success/failure.
- Token issuance.
- Token revocation.
- Authorization decisions.
- Policy modifications.
- Certificate issuance.
- Certificate revocation.
- Banking transaction operations.
- Administrative operations.
- Security simulation results.

### 5.2 Audit Integrity

Implement:

- Persistent audit storage.
- Append-only application-level operations.
- SHA-256 hash chaining.
- Previous-event hash references.
- Audit-chain verification.
- Tampering detection.

The audit implementation must clearly distinguish tamper evidence from guaranteed immutability.

### 5.3 Security Monitoring

Provide:

- Security event aggregation.
- Failed authentication monitoring.
- Repeated access denial detection.
- Suspicious access patterns.
- High-risk transaction alerts.
- Certificate expiration alerts.

---

## 6. Non-Functional Requirements

### 6.1 Performance

- Authentication and authorization must be suitable for interactive demonstrations.
- Avoid unnecessary external service dependencies.
- Support concurrent simulated users.
- Provide response-time metrics.

### 6.2 Security

- Use genuine cryptographic verification.
- Hash passwords securely.
- Protect private signing keys.
- Never expose secrets in frontend code.
- Apply least-privilege principles.
- Validate all external inputs.
- Protect administrative APIs.
- Prevent unauthorized policy modifications.

### 6.3 Reliability

- Support application restart.
- Persist important audit and configuration data.
- Provide deterministic mock datasets.
- Support repeatable security scenarios.

### 6.4 Maintainability

- Modular Java architecture.
- Clear separation of responsibilities.
- Documented APIs.
- Automated tests.
- Architecture Decision Records.
- Consistent error handling.

### 6.5 Portability

The complete demonstration must run locally using Docker Compose.

The user should not need external cloud accounts or commercial services.

---

## 7. Technology Stack

| Layer | Technology |
|---|---|
| Backend | Java 25 |
| Framework | Spring Boot |
| Security | Spring Security |
| JWT | Nimbus JOSE + JWT |
| Frontend | ReactJS |
| Database | H2 |
| Persistence | Spring Data JPA |
| Certificate Tools | OpenSSL |
| API Documentation | Springdoc OpenAPI |
| Testing | JUnit 5 |
| Integration Testing | Testcontainers |
| Deployment | Docker Compose |
| Monitoring | Micrometer, Prometheus, Grafana |

Use compatible stable dependency versions and pin them in the build configuration.

---

## 8. Proposed Implementation Structure

```text
zossen/
├── backend/
│   ├── identity/
│   ├── gateway/
│   ├── policy/
│   ├── certificate/
│   ├── banking/
│   ├── audit/
│   ├── monitoring/
│   └── simulation/
│
├── frontend/
│   ├── dashboard/
│   ├── identity/
│   ├── policies/
│   ├── certificates/
│   ├── sessions/
│   ├── audit/
│   └── security-lab/
│
├── infrastructure/
│   ├── docker/
│   ├── certificates/
│   └── mock-data/
│
├── docs/
│   ├── arc42/
│   ├── adr/
│   ├── security/
│   └── threat-model/
│
├── docker-compose.yml
├── README.md
└── EVOLVING_REQUIREMENT.md
```

This is a proposed logical structure. Existing working components should be retained and extended where possible.

---

## 9. Implementation Roadmap

### Phase 1 — Identity Foundation

**Priority: P0**

- Mock Identity Provider.
- User directory.
- OAuth2 Authorization Code + PKCE.
- OIDC Discovery.
- JWT signing and validation.
- JWKS.
- Login/logout.
- Session management.

**Acceptance:** A user can authenticate through a standards-based local identity provider and access a protected application using a valid token.

### Phase 2 — Zero Trust Authorization

**Priority: P0**

- RBAC.
- ABAC.
- Policy Decision Engine.
- Gateway enforcement.
- Banking API integration.
- Transaction authorization.
- Segregation of duties.

**Acceptance:** Banking API requests are dynamically authorized or rejected according to identity, permissions, resource ownership, and context.

### Phase 3 — Service Identity

**Priority: P1**

- Local CA.
- Certificate registry.
- Certificate lifecycle.
- mTLS.
- Service identity validation.
- Certificate revocation.

**Acceptance:** Trusted services communicate successfully while untrusted or revoked certificates are rejected.

### Phase 4 — Security Operations

**Priority: P1**

- Security dashboard.
- User administration.
- Policy administration.
- Certificate administration.
- Audit management.
- Security monitoring.

**Acceptance:** Administrators can observe and manage security operations through a centralized interface.

### Phase 5 — Security Simulation Lab

**Priority: P1**

- Authentication simulations.
- Authorization simulations.
- Token attack simulations.
- Certificate attack simulations.
- Interactive policy evaluation.
- Explainable decisions.

**Acceptance:** Users can execute security scenarios and observe actual enforcement results and corresponding audit events.

---

## 10. Acceptance Criteria

The evolving implementation is considered complete when the following criteria are satisfied.

| ID | Acceptance Criteria |
|---|---|
| AC-01 | Local identity provider supports OAuth2 authentication |
| AC-02 | OIDC discovery and UserInfo endpoints work |
| AC-03 | JWT is signed and verified cryptographically |
| AC-04 | JWKS supports public key retrieval and rotation |
| AC-05 | Gateway validates authentication |
| AC-06 | Gateway enforces RBAC and ABAC |
| AC-07 | Banking APIs enforce access decisions |
| AC-08 | Segregation of duties is demonstrated |
| AC-09 | Local CA issues X.509 certificates |
| AC-10 | mTLS is enforced between services |
| AC-11 | Revoked certificates are rejected |
| AC-12 | Audit events are persistently stored |
| AC-13 | Audit-chain integrity can be verified |
| AC-14 | Security dashboard displays live application data |
| AC-15 | Security Simulation Lab executes real security scenarios |
| AC-16 | Entire environment starts through Docker Compose |
| AC-17 | Automated security integration tests pass |
| AC-18 | Architecture documentation is maintained |

---

## 11. Documentation Requirements

Maintain the following documentation:

| Document | Purpose |
|---|---|
| README.md | Project overview and quick start |
| EVOLVING_REQUIREMENT.md | Functional and non-functional requirements |
| arc42.md | Architecture documentation |
| C4_CONTEXT.md | System context diagram |
| C4_CONTAINER.md | Container architecture |
| SECURITY_ARCHITECTURE.md | Security architecture |
| THREAT_MODEL.md | Threat identification and mitigation |
| API_SPECIFICATION.md | API contracts |
| SECURITY_SCENARIOS.md | Demonstration scenarios |
| ADR/ | Architecture Decision Records |

Architecture diagrams should show identity flows, authentication flows, authorization decisions, service trust, and audit interactions.

---

## 12. Development Constraints

The following constraints are mandatory:

1. Do not introduce external identity provider dependencies.
2. Do not require external banking integrations.
3. Do not require paid infrastructure.
4. Use synthetic users and transaction records.
5. Keep the entire environment locally runnable.
6. Prioritize working demonstrations over unnecessary infrastructure complexity.
7. Avoid implementing features that do not contribute to the security architecture objectives.
8. Preserve existing working Zossen functionality.
9. Maintain automated tests for security-critical functionality.
10. Clearly document simulated components versus genuinely implemented security mechanisms.

---

## 13. Definition of Done

A feature is considered complete when:

- Its backend implementation is functional.
- Its frontend demonstration is available where applicable.
- Its API is documented.
- Its security behavior is tested.
- Its relevant audit events are generated.
- Its architecture documentation is updated.
- Its demonstration scenario is repeatable.
- Its implementation runs without external infrastructure dependencies.

---

## 14. Final Product Vision

Zossen should become a self-contained enterprise Zero Trust Banking Security Reference Platform.

The project should allow developers, architects, security professionals, and technical interviewers to explore how modern enterprise security works through practical demonstrations.

Its primary differentiator is not the number of security technologies integrated, but the ability to demonstrate and explain:

- Who is requesting access?
- How is the identity verified?
- What permissions does the identity have?
- Is the requested operation permitted in the current context?
- Is the calling service trusted?
- Why was access granted or denied?
- Can the security decision be independently audited?

**The ultimate objective is to demonstrate that Zero Trust is an architectural approach to continuously evaluating trust, not simply an authentication mechanism.**