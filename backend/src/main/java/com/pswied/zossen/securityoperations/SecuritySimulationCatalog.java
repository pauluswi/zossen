package com.pswied.zossen.securityoperations;

import java.util.List;
import java.util.Map;

public final class SecuritySimulationCatalog {

    private static final Map<String, Scenario> SCENARIOS = Map.ofEntries(
            Map.entry("auth-valid-login", scenario("auth-valid-login", "Authentication",
                    "Valid synthetic credentials", "simulation-user", "Authenticate with the seeded local identity",
                    "SUCCESS")),
            Map.entry("auth-invalid-password", scenario("auth-invalid-password", "Authentication",
                    "Incorrect password", "simulation-user", "Verify credentials without changing lockout counters",
                    "REJECTED")),
            Map.entry("token-valid", scenario("token-valid", "Token validation",
                    "Valid signed JWT with an active session", "simulation-user",
                    "Validate a correctly signed local JWT", "HTTP 200")),
            Map.entry("token-expired", scenario("token-expired", "Token validation",
                    "Expired signed JWT", "simulation-user", "Validate an expired locally signed JWT",
                    "HTTP 401")),
            Map.entry("token-tampered", scenario("token-tampered", "Token validation",
                    "Modified JWT signature", "simulation-user", "Validate a signature-tampered JWT",
                    "HTTP 401")),
            Map.entry("token-revoked", scenario("token-revoked", "Token validation",
                    "JWT with a revoked session", "simulation-user", "Validate a token after session revocation",
                    "HTTP 401")),
            Map.entry("token-invalid-issuer", scenario("token-invalid-issuer", "Token validation",
                    "JWT signed by a trusted key with an invalid issuer", "simulation-user",
                    "Validate issuer claims", "HTTP 401")),
            Map.entry("token-invalid-audience", scenario("token-invalid-audience", "Token validation",
                    "JWT signed by a trusted key with an invalid audience", "simulation-user",
                    "Validate audience claims", "HTTP 401")),
            Map.entry("authz-valid-role-scope", scenario("authz-valid-role-scope", "Authorization",
                    "Permitted role and approval scope", "simulation-user",
                    "Approve another maker's low-risk transfer in the same department", "ALLOW")),
            Map.entry("authz-missing-permission", scenario("authz-missing-permission", "Authorization",
                    "Approval scope is missing", "simulation-user",
                    "Request transfer approval without the required scope", "DENY")),
            Map.entry("authz-department-mismatch", scenario("authz-department-mismatch", "Authorization",
                    "Transfer belongs to another department", "simulation-user",
                    "Approve an operations transfer from a branch identity", "DENY")),
            Map.entry("authz-self-approval", scenario("authz-self-approval", "Authorization",
                    "Maker attempts to approve their own transfer", "simulation-user",
                    "Approve a transfer created by the same identity", "DENY")),
            Map.entry("authz-high-risk-mfa", scenario("authz-high-risk-mfa", "Authorization",
                    "High-risk transfer without MFA", "simulation-user",
                    "Approve a high-risk transfer without OTP authentication", "STEP_UP")),
            Map.entry("mtls-trusted-certificate", scenario("mtls-trusted-certificate", "Service identity",
                    "Registered payment-service certificate", "payment-service",
                    "Call the protected local HTTPS service endpoint", "ALLOW")),
            Map.entry("mtls-unknown-ca", scenario("mtls-unknown-ca", "Service identity",
                    "Client certificate signed by an unknown CA", "unknown-service",
                    "Attempt a local HTTPS connection with an untrusted client certificate",
                    "TLS REJECTION")),
            Map.entry("mtls-expired-certificate", scenario("mtls-expired-certificate", "Service identity",
                    "Expired client certificate", "security-lab-service",
                    "Attempt a local HTTPS connection with an expired certificate", "TLS REJECTION")),
            Map.entry("mtls-revoked-certificate", scenario("mtls-revoked-certificate", "Service identity",
                    "Revoked client certificate", "security-lab-service",
                    "Attempt a local HTTPS connection with a revoked certificate", "TLS REJECTION")),
            Map.entry("mtls-identity-mismatch", scenario("mtls-identity-mismatch", "Service identity",
                    "Certificate subject does not match the registered service", "security-lab-service",
                    "Attempt a local HTTPS connection with a mismatched identity", "TLS REJECTION"))
    );

    private SecuritySimulationCatalog() {
    }

    public static List<Scenario> list() {
        return SCENARIOS.values().stream().sorted(java.util.Comparator.comparing(Scenario::category)
                .thenComparing(Scenario::id)).toList();
    }

    public static Scenario get(String scenarioId) {
        Scenario scenario = SCENARIOS.get(scenarioId);
        if (scenario == null) {
            throw new IllegalArgumentException("Unknown security simulation");
        }
        return scenario;
    }

    private static Scenario scenario(String id, String category, String description, String identity,
                                     String operation, String expectedOutcome) {
        return new Scenario(id, category, description, identity, operation, expectedOutcome);
    }

    public record Scenario(String id, String category, String description, String selectedIdentity,
                           String requestedOperation, String expectedOutcome) {
    }
}
