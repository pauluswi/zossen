package com.pswied.zossen.ztrust.gateway;

import com.pswied.zossen.ztrust.audit.AuditService;
import com.pswied.zossen.ztrust.security.AccessDecision;
import com.pswied.zossen.ztrust.security.PolicyDecisionEngine;
import com.pswied.zossen.ztrust.security.PolicyDecisionException;
import com.pswied.zossen.ztrust.security.PolicyRequest;
import com.pswied.zossen.ztrust.transaction.MockTransferCatalog;
import com.pswied.zossen.ztrust.transaction.SecureTransactionService;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The Policy Enforcement Point (PEP).
 * All high-risk requests MUST pass through this gateway.
 * It enforces Zero-Trust principles: Verify Explicitly, Least Privilege.
 */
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

    public AccessDecision approveTransaction(String transactionId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = auth.getName();
        Jwt jwt = (Jwt) auth.getPrincipal();
        Set<String> roles = auth.getAuthorities().stream()
                .map(Object::toString)
                .collect(Collectors.toUnmodifiableSet());
        Set<String> scopes = Arrays.stream(jwt.getClaimAsString("scope").split("\\s+"))
                .collect(Collectors.toUnmodifiableSet());
        Collection<String> amr = jwt.getClaimAsStringList("amr");
        Set<String> authenticationMethods = amr == null
                ? Set.of()
                : Set.copyOf(amr);
        MockTransferCatalog.TransferResource transfer = transferCatalog.findById(transactionId).orElse(null);
        PolicyRequest request = new PolicyRequest(
                actor,
                roles,
                scopes,
                authenticationMethods,
                jwt.getClaimAsString("department"),
                "/backoffice/transfers/" + transactionId + "/approve",
                transfer == null ? null : transfer.owner(),
                transfer == null ? null : transfer.department(),
                transfer == null ? java.math.BigDecimal.ZERO : transfer.amount(),
                transfer == null ? null : transfer.risk());
        AccessDecision decision = policyDecisionEngine.evaluateTransferApproval(request);
        auditService.logTransaction(actor, "ACCESS_DECISION", decision.resource(),
                decision.decision().name(), "policy=" + decision.policy() + "; reason=" + decision.reason());
        if (decision.decision() != AccessDecision.Outcome.ALLOW) {
            throw new PolicyDecisionException(decision);
        }

        auditService.logTransaction(actor, "ATTEMPT_APPROVAL", transactionId, "PENDING", "Policy checks passed");
        transactionService.executeApproval(transactionId, actor);
        return decision;
    }
}
