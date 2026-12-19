package com.pswied.zossen.ztrust.security;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class PolicyDecisionEngine {

    public static final String TRANSFER_APPROVAL_POLICY = "TRANSFER_APPROVAL_POLICY";
    private static final BigDecimal MFA_THRESHOLD = new BigDecimal("10000.00");

    private final RbacEvaluator rbacEvaluator;

    public PolicyDecisionEngine(RbacEvaluator rbacEvaluator) {
        this.rbacEvaluator = rbacEvaluator;
    }

    public AccessDecision evaluateTransferApproval(PolicyRequest request) {
        if (!request.scopes().contains("transfers:approve")) {
            return decision(request, AccessDecision.Outcome.DENY, "SCOPE_NOT_GRANTED");
        }
        if (!rbacEvaluator.hasPermission(request.roles(), "transfers:approve")) {
            return decision(request, AccessDecision.Outcome.DENY, "ROLE_NOT_PERMITTED");
        }
        if (request.resourceOwner() == null) {
            return decision(request, AccessDecision.Outcome.DENY, "RESOURCE_NOT_FOUND");
        }

        boolean administrator = rbacEvaluator.isAdministrator(request.roles());
        if (!administrator && request.subject().equals(request.resourceOwner())) {
            return decision(request, AccessDecision.Outcome.DENY,
                    "SEGREGATION_OF_DUTIES_VIOLATION");
        }
        if (!administrator && !request.subjectDepartment().equals(request.resourceDepartment())) {
            return decision(request, AccessDecision.Outcome.DENY, "DEPARTMENT_MISMATCH");
        }
        if (requiresMfa(request) && !request.authenticationMethods().contains("otp")) {
            return decision(request, AccessDecision.Outcome.STEP_UP, "MFA_REQUIRED");
        }
        return decision(request, AccessDecision.Outcome.ALLOW, "POLICY_MATCH");
    }

    private static boolean requiresMfa(PolicyRequest request) {
        return "HIGH".equals(request.risk()) || request.amount().compareTo(MFA_THRESHOLD) >= 0;
    }

    private static AccessDecision decision(PolicyRequest request, AccessDecision.Outcome outcome, String reason) {
        return new AccessDecision(outcome, request.subject(), request.resource(), reason,
                TRANSFER_APPROVAL_POLICY);
    }
}
