package com.pswied.zossen.securityoperations;

import com.pswied.zossen.ztrust.audit.AuditEvent;
import com.pswied.zossen.ztrust.audit.AuditService;
import com.pswied.zossen.ztrust.security.AccessDecision;
import com.pswied.zossen.ztrust.security.PolicyConfigurationService;
import com.pswied.zossen.ztrust.security.PolicyRequest;
import com.pswied.zossen.ztrust.security.PolicyDecisionEngine;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/security-operations/admin/policies")
public class PolicyAdministrationController {

    private static final String SIMULATION_RESOURCE = "/policies/simulations/transfer-approval";

    private final PolicyConfigurationService policyConfigurationService;
    private final PolicyDecisionEngine policyDecisionEngine;
    private final AuditService auditService;

    public PolicyAdministrationController(PolicyConfigurationService policyConfigurationService,
                                          PolicyDecisionEngine policyDecisionEngine,
                                          AuditService auditService) {
        this.policyConfigurationService = policyConfigurationService;
        this.policyDecisionEngine = policyDecisionEngine;
        this.auditService = auditService;
    }

    @GetMapping
    public List<PolicyConfigurationService.PolicyConfiguration> listPolicies() {
        return policyConfigurationService.listPolicies();
    }

    @PutMapping("/{policyName}")
    public PolicyConfigurationService.PolicyConfiguration updatePolicy(
            @PathVariable String policyName, @RequestBody PolicyUpdateRequest request) {
        return policyConfigurationService.updatePolicy(policyName,
                request == null ? null : request.active(),
                request == null ? null : request.mfaThreshold());
    }

    @PostMapping("/simulate")
    public AccessDecision simulateTransferApproval(@RequestBody TransferApprovalSimulationRequest request) {
        if (request == null || request.subject() == null || request.subject().isBlank() ||
                request.subjectDepartment() == null || request.subjectDepartment().isBlank() ||
                request.resourceOwner() == null || request.resourceOwner().isBlank() ||
                request.resourceDepartment() == null || request.resourceDepartment().isBlank() ||
                request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) < 0 ||
                request.risk() == null || request.risk().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "All simulation fields are required");
        }

        Set<String> roles = request.roles() == null ? Set.of() : Set.copyOf(request.roles());
        Set<String> scopes = request.scopes() == null ? Set.of() : Set.copyOf(request.scopes());
        Set<String> authenticationMethods = request.mfaAuthenticated() ? Set.of("otp") : Set.of();
        PolicyRequest policyRequest = new PolicyRequest(request.subject(), roles, scopes,
                authenticationMethods, request.subjectDepartment(), SIMULATION_RESOURCE,
                request.resourceOwner(), request.resourceDepartment(), request.amount(), request.risk());
        AccessDecision decision = policyDecisionEngine.evaluateTransferApproval(policyRequest);
        auditService.logTransaction(request.subject(), "POLICY_SIMULATION", decision.resource(),
                decision.decision().name(),
                "policy=" + decision.policy() + "; reason=" + decision.reason());
        return decision;
    }

    @GetMapping("/decisions")
    public List<AuditEvent> policyDecisionHistory() {
        return auditService.getAuditLogs().stream()
                .filter(event -> "ACCESS_DECISION".equals(event.getAction()) ||
                        "POLICY_SIMULATION".equals(event.getAction()))
                .sorted(java.util.Comparator.comparing(AuditEvent::getTimestamp).reversed())
                .limit(50)
                .toList();
    }

    public record PolicyUpdateRequest(Boolean active, BigDecimal mfaThreshold) {
    }

    public record TransferApprovalSimulationRequest(String subject, Set<String> roles, Set<String> scopes,
                                                   String subjectDepartment, String resourceOwner,
                                                   String resourceDepartment, BigDecimal amount,
                                                   String risk, boolean mfaAuthenticated) {
    }
}
