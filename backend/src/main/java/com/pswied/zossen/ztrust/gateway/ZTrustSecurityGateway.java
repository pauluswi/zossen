package com.pswied.zossen.ztrust.gateway;

import com.pswied.zossen.ztrust.audit.AuditService;
import com.pswied.zossen.ztrust.security.AccessDecision;
import com.pswied.zossen.ztrust.security.PolicyDecisionEngine;
import com.pswied.zossen.ztrust.security.PolicyDecisionException;
import com.pswied.zossen.ztrust.security.PolicyRequest;
import com.pswied.zossen.ztrust.transaction.MockTransferCatalog;
import com.pswied.zossen.ztrust.transaction.SecureTransactionService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class ZTrustSecurityGateway {

    private final SecureTransactionService transactionService;
    private final AuditService auditService;
    private final PolicyDecisionEngine policyDecisionEngine;
    private final MockTransferCatalog transferCatalog;

    public ZTrustSecurityGateway(SecureTransactionService transactionService, AuditService auditService,
                                 PolicyDecisionEngine policyDecisionEngine, MockTransferCatalog transferCatalog) {
        this.transactionService = transactionService;
        this.auditService = auditService;
        this.policyDecisionEngine = policyDecisionEngine;
        this.transferCatalog = transferCatalog;
    }

    public AccessDecision authorizeBankingCollection(String permission, String resource) {
        return authorizePermission(permission, resource, null, null, false);
    }

    public AccessDecision authorizeAccountRead(String owner, String department, String accountId) {
        return authorizePermission("accounts:read", "/api/accounts/" + accountId,
                owner, department, true);
    }

    public AccessDecision authorizeTransferCreation(String sourceOwner, String sourceDepartment) {
        return authorizePermission("transfers:create", "/api/transfers",
                sourceOwner, sourceDepartment, true);
    }

    public AccessDecision authorizeTransferRead(String owner, String department, String transferId) {
        return authorizePermission("transfers:read", "/api/transfers/" + transferId,
                owner, department, false);
    }

    public AccessDecision approveTransaction(String transactionId) {
        return approveTransaction(transactionId, "/backoffice/transfers/" + transactionId + "/approve");
    }

    public AccessDecision approveApiTransfer(String transactionId) {
        return approveTransaction(transactionId, "/api/transfers/" + transactionId + "/approve");
    }

    public AccessDecision rejectTransaction(String transactionId) {
        PolicyRequest request = transferPolicyRequest(transactionId,
                "/api/transfers/" + transactionId + "/reject");
        AccessDecision decision = policyDecisionEngine.evaluateTransferRejection(request);
        recordDecision(decision);
        if (decision.decision() != AccessDecision.Outcome.ALLOW) {
            throw new PolicyDecisionException(decision);
        }
        auditService.logTransaction(request.subject(), "ATTEMPT_REJECTION", transactionId, "PENDING",
                "Policy checks passed");
        return decision;
    }

    private AccessDecision approveTransaction(String transactionId, String resource) {
        PolicyRequest request = transferPolicyRequest(transactionId, resource);
        AccessDecision decision = policyDecisionEngine.evaluateTransferApproval(request);
        recordDecision(decision);
        if (decision.decision() != AccessDecision.Outcome.ALLOW) {
            throw new PolicyDecisionException(decision);
        }

        auditService.logTransaction(request.subject(), "ATTEMPT_APPROVAL", transactionId,
                "PENDING", "Policy checks passed");
        transactionService.executeApproval(transactionId, request.subject());
        return decision;
    }

    private AccessDecision authorizePermission(String permission, String resource, String owner,
                                               String resourceDepartment, boolean ownerOnly) {
        RequestIdentity identity = currentIdentity();
        AccessDecision decision = policyDecisionEngine.evaluatePermission(identity.subject(), identity.roles(),
                identity.scopes(), permission, resource, owner, resourceDepartment,
                identity.department(), ownerOnly);
        recordDecision(decision);
        if (decision.decision() != AccessDecision.Outcome.ALLOW) {
            throw new PolicyDecisionException(decision);
        }
        return decision;
    }

    private PolicyRequest transferPolicyRequest(String transferId, String resource) {
        RequestIdentity identity = currentIdentity();
        MockTransferCatalog.TransferResource transfer = transferCatalog.findById(transferId).orElse(null);
        Collection<String> amr = identity.jwt().getClaimAsStringList("amr");
        Set<String> authenticationMethods = amr == null ? Set.of() : Set.copyOf(amr);
        return new PolicyRequest(
                identity.subject(),
                identity.roles(),
                identity.scopes(),
                authenticationMethods,
                identity.department(),
                resource,
                transfer == null ? null : transfer.owner(),
                transfer == null ? null : transfer.department(),
                transfer == null ? BigDecimal.ZERO : transfer.amount(),
                transfer == null ? null : transfer.risk());
    }

    private RequestIdentity currentIdentity() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Jwt jwt = (Jwt) authentication.getPrincipal();
        String scope = jwt.getClaimAsString("scope");
        Set<String> scopes = scope == null || scope.isBlank()
                ? Set.of()
                : Arrays.stream(scope.split("\\s+")).collect(Collectors.toUnmodifiableSet());
        Set<String> roles = authentication.getAuthorities().stream()
                .map(Object::toString)
                .collect(Collectors.toUnmodifiableSet());
        return new RequestIdentity(authentication.getName(), roles, scopes,
                jwt.getClaimAsString("department"), jwt);
    }

    private void recordDecision(AccessDecision decision) {
        auditService.logTransaction(decision.subject(), "ACCESS_DECISION", decision.resource(),
                decision.decision().name(), "policy=" + decision.policy() + "; reason=" + decision.reason());
    }

    private record RequestIdentity(String subject, Set<String> roles, Set<String> scopes,
                                   String department, Jwt jwt) {
    }
}
