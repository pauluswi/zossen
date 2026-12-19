package com.pswied.zossen.securityoperations;

import com.pswied.zossen.mockidp.MockIdpService;
import com.pswied.zossen.mockidp.jwt.JwtTokenGenerator;
import com.pswied.zossen.mockidp.session.MockSession;
import com.pswied.zossen.mockidp.session.MockSessionService;
import com.pswied.zossen.serviceidentity.MutualTlsServiceEndpoint;
import com.pswied.zossen.serviceidentity.ServiceCertificateManager;
import com.pswied.zossen.ztrust.audit.AuditEvent;
import com.pswied.zossen.ztrust.audit.AuditService;
import com.pswied.zossen.ztrust.security.AccessDecision;
import com.pswied.zossen.ztrust.security.PolicyDecisionEngine;
import com.pswied.zossen.ztrust.security.PolicyRequest;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.SocketException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

import static com.pswied.zossen.securityoperations.SecuritySimulationCatalog.Scenario;

@Service
public class SecuritySimulationService {

    private final MockIdpService mockIdpService;
    private final MockSessionService sessionService;
    private final JwtTokenGenerator tokenGenerator;
    private final JwtDecoder jwtDecoder;
    private final PolicyDecisionEngine policyDecisionEngine;
    private final ServiceCertificateManager certificateManager;
    private final MutualTlsServiceEndpoint tlsEndpoint;
    private final AuditService auditService;

    public SecuritySimulationService(MockIdpService mockIdpService,
                                     MockSessionService sessionService,
                                     JwtTokenGenerator tokenGenerator,
                                     JwtDecoder jwtDecoder,
                                     PolicyDecisionEngine policyDecisionEngine,
                                     ServiceCertificateManager certificateManager,
                                     MutualTlsServiceEndpoint tlsEndpoint,
                                     AuditService auditService) {
        this.mockIdpService = mockIdpService;
        this.sessionService = sessionService;
        this.tokenGenerator = tokenGenerator;
        this.jwtDecoder = jwtDecoder;
        this.policyDecisionEngine = policyDecisionEngine;
        this.certificateManager = certificateManager;
        this.tlsEndpoint = tlsEndpoint;
        this.auditService = auditService;
    }

    public SimulationResult run(String scenarioId) {
        Scenario scenario = SecuritySimulationCatalog.get(scenarioId);
        String previousCorrelationId = MDC.get("correlationId");
        String correlationId = previousCorrelationId == null ? UUID.randomUUID().toString() : previousCorrelationId;
        if (previousCorrelationId == null) {
            MDC.put("correlationId", correlationId);
        }
        try {
            SimulationOutcome outcome = switch (scenario.id()) {
                case "auth-valid-login", "auth-invalid-password" -> runAuthentication(scenario);
                case "token-valid", "token-expired", "token-tampered", "token-revoked",
                        "token-invalid-issuer", "token-invalid-audience" -> runTokenValidation(scenario);
                case "authz-valid-role-scope", "authz-missing-permission", "authz-department-mismatch",
                        "authz-self-approval", "authz-high-risk-mfa" -> runAuthorization(scenario);
                case "mtls-trusted-certificate", "mtls-unknown-ca", "mtls-expired-certificate",
                        "mtls-revoked-certificate", "mtls-identity-mismatch" -> runCertificate(scenario);
                default -> throw new IllegalArgumentException("Unknown security simulation");
            };
            AuditEvent event = auditService.logTransaction(scenario.selectedIdentity(), "SECURITY_SIMULATION",
                    scenario.id(), outcome.finalResult(),
                    "authentication=" + outcome.authenticationOutcome() +
                            "; authorization=" + outcome.authorizationOutcome() +
                            "; policy=" + outcome.policyOutcome() +
                            "; transport=" + outcome.transportOutcome());
            return new SimulationResult(scenario.id(), scenario.selectedIdentity(), scenario.requestedOperation(),
                    outcome.authenticationOutcome(), outcome.authorizationOutcome(), outcome.policyOutcome(),
                    outcome.finalResult(), outcome.transportOutcome(), event.getId(),
                    event.getCorrelationId(), outcome.explanation(), Instant.now());
        } finally {
            if (previousCorrelationId == null) {
                MDC.remove("correlationId");
            }
        }
    }

    private SimulationOutcome runAuthentication(Scenario scenario) {
        if ("auth-valid-login".equals(scenario.id())) {
            var authentication = mockIdpService.simulateLogin(scenario.selectedIdentity(), "DemoPass123!");
            sessionService.revoke(authentication.session_id());
            return new SimulationOutcome("SUCCESS", "NOT_EVALUATED", "NOT_EVALUATED",
                    "ALLOW", "HTTP 200", "Local identity credentials were accepted.");
        }
        boolean accepted = mockIdpService.verifyCredentialsForSimulation(
                scenario.selectedIdentity(), "incorrect-password");
        if (accepted) {
            throw new IllegalStateException("Invalid-credential simulation unexpectedly succeeded");
        }
        return new SimulationOutcome("REJECTED", "NOT_EVALUATED", "NOT_EVALUATED",
                "DENY", "HTTP 401", "Credentials were rejected without changing login lockout counters.");
    }

    private SimulationOutcome runTokenValidation(Scenario scenario) {
        var authentication = mockIdpService.simulateLogin(scenario.selectedIdentity(), "DemoPass123!");
        MockSession session = sessionService.findById(authentication.session_id());
        if (session == null) {
            throw new IllegalStateException("Simulation session was not created");
        }
        try {
            String token = "token-tampered".equals(scenario.id())
                    ? tamperSignature(authentication.access_token())
                    : tokenGenerator.generateSimulationToken(session, scenario.id());
            if ("token-revoked".equals(scenario.id()) && !sessionService.revoke(session.getId())) {
                throw new IllegalStateException("Simulation session could not be revoked");
            }
            try {
                jwtDecoder.decode(token);
                return new SimulationOutcome("SUCCESS", "NOT_EVALUATED", "NOT_EVALUATED",
                        "ALLOW", "HTTP 200", "The real JWT decoder accepted the signed token.");
            } catch (JwtException exception) {
                return new SimulationOutcome("REJECTED", "NOT_EVALUATED", "NOT_EVALUATED",
                        "DENY", "HTTP 401", "The real JWT decoder rejected the token: " +
                        safeJwtFailure(exception));
            }
        } finally {
            sessionService.revoke(session.getId());
        }
    }

    private SimulationOutcome runAuthorization(Scenario scenario) {
        MockIdpService.AuthorizationAuthentication initialAuthentication =
                mockIdpService.beginAuthorization(scenario.selectedIdentity(), "DemoPass123!");
        MockIdpService.AuthenticatedIdentity identity = initialAuthentication.requiresMfa()
                ? mockIdpService.verifyAuthorizationMfa(initialAuthentication.challengeId(),
                        initialAuthentication.demoOtp())
                : initialAuthentication.identity();
        Set<String> roles = Set.of(identity.role());
        Set<String> scopes = "authz-missing-permission".equals(scenario.id())
                ? Set.of("transfers:read") : Set.of("transfers:approve");
        String resourceOwner = "authz-self-approval".equals(scenario.id())
                ? identity.username() : "alice";
        String resourceDepartment = "authz-department-mismatch".equals(scenario.id())
                ? "OPERATIONS" : identity.department();
        String risk = "authz-high-risk-mfa".equals(scenario.id()) ? "HIGH" : "LOW";
        Set<String> authenticationMethods = identity.mfaAuthenticated() ? Set.of("otp") : Set.of();
        PolicyRequest request = new PolicyRequest(identity.username(), roles, scopes, authenticationMethods,
                identity.department(),
                "/transfers/simulated", resourceOwner, resourceDepartment, new BigDecimal("100.00"), risk);
        AccessDecision decision = policyDecisionEngine.evaluateTransferApproval(request);
        String finalResult = switch (decision.decision()) {
            case ALLOW -> "ALLOW";
            case DENY -> "DENY";
            case STEP_UP -> "STEP_UP";
        };
        int status = switch (decision.decision()) {
            case ALLOW -> HttpStatus.OK.value();
            case DENY -> HttpStatus.FORBIDDEN.value();
            case STEP_UP -> HttpStatus.PRECONDITION_REQUIRED.value();
        };
        return new SimulationOutcome(identity.mfaAuthenticated() ? "SUCCESS_MFA" : "SUCCESS",
                finalResult, decision.decision().name(),
                finalResult, "HTTP " + status, "Policy " + decision.policy() + " returned " +
                decision.decision() + " (" + decision.reason() + ").");
    }

    private SimulationOutcome runCertificate(Scenario scenario) {
        try (ServiceCertificateManager.SimulationTlsClient client =
                     certificateManager.createSimulationTlsClient(scenario.id())) {
            HttpClient httpClient = HttpClient.newBuilder()
                    .sslContext(client.sslContext())
                    .connectTimeout(Duration.ofSeconds(3))
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://localhost:" + tlsEndpoint.port() + "/identity"))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            boolean accepted = response.statusCode() == HttpStatus.OK.value();
            String result = accepted ? "ALLOW" : "DENY";
            return new SimulationOutcome(accepted ? "SUCCESS" : "REJECTED",
                    accepted ? "ALLOW" : "DENY", accepted ? "ALLOW" : "DENY",
                    result, "HTTP " + response.statusCode(),
                    accepted ? "The local mTLS endpoint accepted the registered client certificate."
                            : "The local mTLS endpoint returned HTTP " + response.statusCode() + ".");
        } catch (IOException exception) {
            if (!hasTlsFailure(exception)) {
                throw new IllegalStateException("Could not reach the local mTLS endpoint", exception);
            }
            return new SimulationOutcome("REJECTED", "DENY", "DENY",
                    "DENY", "TLS REJECTED",
                    "The local mTLS handshake rejected the client certificate.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The local mTLS simulation was interrupted", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not execute the local certificate simulation", exception);
        }
    }

    private String tamperSignature(String token) {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new IllegalStateException("Generated simulation token is malformed");
        }
        byte[] signature = Base64.getUrlDecoder().decode(parts[2]);
        signature[0] ^= 1;
        return parts[0] + "." + parts[1] + "." +
                Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
    }

    private boolean hasTlsFailure(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof SSLException) {
                return true;
            }
            if (cause instanceof IOException && cause.getMessage() != null &&
                    cause.getMessage().contains("HTTP/1.1 header parser received no bytes")) {
                return true;
            }
            if (cause instanceof SocketException && "Connection reset".equals(cause.getMessage())) {
                return true;
            }
        }
        return false;
    }

    private String safeJwtFailure(JwtException exception) {
        String message = exception.getMessage();
        return message == null ? "invalid token" : message.replaceAll("[\\r\\n]", " ");
    }

    private record SimulationOutcome(String authenticationOutcome, String authorizationOutcome,
                                     String policyOutcome, String finalResult, String transportOutcome,
                                     String explanation) {
    }

    public record SimulationResult(String scenarioId, String selectedIdentity, String requestedOperation,
                                   String authenticationOutcome, String authorizationOutcome,
                                   String policyOutcome, String finalResult, String transportOutcome,
                                   String auditEventId, String correlationId, String explanation,
                                   Instant executedAt) {
    }
}
