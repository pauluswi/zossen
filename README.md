# 🏦 Zossen - Zero-Trust Banking Platform

![Java](https://img.shields.io/badge/Java-25-orange?style=for-the-badge&logo=java)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen?style=for-the-badge&logo=springboot)
![React](https://img.shields.io/badge/React-18-blue?style=for-the-badge&logo=react)
![Vite](https://img.shields.io/badge/Vite-5.0-purple?style=for-the-badge&logo=vite)
![Security](https://img.shields.io/badge/Security-Zero%20Trust-red?style=for-the-badge&logo=security)
![Audit](https://img.shields.io/badge/Audit-Immutable-darkgreen?style=for-the-badge&logo=logstash)

> A security-focused showcase for distributed banking systems, demonstrating Zero-Trust architecture, role-based access, and immutable audit trails.

---

## 🏛️ Regulatory & Compliance Architecture

This project is a technical showcase demonstrating a **Zero-Trust security architecture** for banking middleware, designed with principles relevant to the financial sector in mind.

The architecture emphasizes **traceability, immutability, and explicit verification**, aligning with the expectations of regulatory bodies like **BaFin** and standards such as **MaRisk** and **BAIT**.

**Key features demonstrated:**
*   **Immutable, Hash-Chained Audit Trail**: An audit log designed to be tamper-evident, a core requirement for compliance.
*   **Automated Risk Classification**: Events are automatically classified (`INFO`, `WARNING`, `CRITICAL`), enabling focused regulatory reporting.
*   **Strict Role-Based Access Control (RBAC)**: A clear separation of duties is enforced between operational roles (e.g., `Supervisor`) and oversight roles (e.g., `Auditor`).
*   **Secure, Decoupled Architecture**: The system is built with decoupled microservices (Java/Spring Boot) and a modern frontend (React), communicating via secure, token-based APIs.

This showcase serves as a practical example of how to build secure, compliant, and modern banking systems.

---

## 🚀 Local Development

The showcase runs directly on your machine; Docker and external identity, banking, or cloud platforms are not required. The identity provider and banking behavior are local mocks. User accounts, sessions, refresh tokens, and RSA signing keys are stored under `~/.cache/zossen`; transient audit events, MFA challenges, and authorization codes remain in memory.

**Prerequisites:** Java 25, Node.js, npm, and internet access on first run. If Maven is not installed, the script downloads Maven 3.9.12 into your user cache (`~/.cache/zossen`).

```sh
./demo.sh
```

The script starts the backend, waits for its health check, then starts the UI. Press `Ctrl+C` to stop both. It runs `npm ci` automatically if frontend dependencies are missing.

To run tests separately:

```sh
~/.cache/zossen/apache-maven-3.9.12/bin/mvn test
```

The UI is available at `http://localhost:5173`. Demo password: `DemoPass123!`. Bob (supervisor) and David (admin) require a simulated OTP, which is shown in the UI for the local demo. Sign-in uses a local OAuth2/OIDC authorization-code flow with PKCE S256. The mock banking APIs expose synthetic accounts and in-memory transfers; approvals are evaluated by a local RBAC/ABAC policy engine, and approved transfers update mock balances. Self-approval and department mismatches are denied, while high-risk or high-value transfers require MFA. David's security dashboard provides live metrics, policy controls and simulation, user/session administration, and certificate lifecycle controls; the audit view supports correlation-ID search and chain verification. Service identity uses a local X.509 CA and a separate loopback mTLS listener on port `8443`; no external identity platform or Docker is required. The backend exposes discovery at `http://localhost:8080/.well-known/openid-configuration`, JWKS at `http://localhost:8080/oauth2/jwks`, its OpenAPI document at `http://localhost:8080/v3/api-docs`, and a health check at `http://localhost:8080/actuator/health`.

---

## 📚 Project Documentation

This README serves as the central hub for all project documentation.

### 📄 Project Overview

- **[Z-Trust Platform Overview](docs/Z-TRUST.md)**: A detailed overview of the project's goals, principles, and security features.
- **[Evolving Requirements V2](docs/REQUIREMENT_V2.md)**: The proposed mock-first roadmap for expanding the security showcase.

### 🏛️ Core Architecture & Design

High-level diagrams and specifications that define the system's structure and behavior.

- **[arc42 Architecture Documentation](docs/architecture/arc42.md)**: Comprehensive architecture documentation following the arc42 template.
- **[Architecture Decision Records (ADRs)](docs/architecture/ADR/)**: Documented architectural decisions and their rationale.
- **[Architectural Trade-Offs](docs/architecture/TRADE-OFF.md)**: Summary of key architectural trade-offs made.
- **[European Standards and Regulatory Alignment](docs/EUROPEAN_STANDARDS.md)**: Details on how the project aligns with European financial regulations and information security standards.
- **[Architecture Diagram](docs/Arch.md)**: Visual overview of all system components and their interactions.
- **[Authentication Flow](docs/AUTH_FLOW.md)**: Step-by-step diagram of the user authentication and token flow.
- **[Audit & Risk Event Specification](docs/AUDIT_RISK_EVENT.md)**: The detailed design document for the BaFin-style audit and risk engine.

### 📦 Components

Detailed documentation for each major component of the application.

#### Backend Modules (Java / Spring Boot)

- **[Backoffice Module](backend/src/main/java/com/pswied/zossen/backoffice/README.md)**: Handles business logic and delegates to Z-Trust.
- **[Security Module](backend/src/main/java/com/pswied/zossen/security/README.md)**: Manages JWT validation and identity extraction.
- **[Z-Trust Gateway](backend/src/main/java/com/pswied/zossen/ztrust/gateway/README.md)**: The core Policy Enforcement Point.
- **[Z-Trust Audit Module](backend/src/main/java/com/pswied/zossen/ztrust/audit/README.md)**: The immutable, hash-chained audit log engine.
- **[Z-Trust Transaction Module](backend/src/main/java/com/pswied/zossen/ztrust/transaction/README.md)**: The secure execution layer for financial operations.

#### Frontend UI (React / Material UI)

- **[Backoffice UI Guide](backoffice-ui/README.md)**: Instructions for running the frontend and a detailed walkthrough of the user flow with screenshots.

### 🧪 Testing

- **[API Testing Guide (cURL)](docs/API_TESTING.md)**: A guide with `curl` commands for manually testing the security of the backend API.