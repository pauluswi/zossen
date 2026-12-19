package com.pswied.zossen.ztrust.security;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class PolicyDecisionEngine {

    public static final String TRANSFER_APPROVAL_POLICY = "TRANSFER_APPROVAL_POLICY";
    public static final String TRANSFER_REJECTION_POLICY = "TRANSFER_REJECTION_POLICY";
    public static final String BANKING_API_POLICY = "BANKING_API_POLICY";

    private final RbacEvaluator rbacEvaluator;
    private final PolicyConfigurationService policyConfigurationService;

    public PolicyDecisionEngine(RbacEvaluator rbacEvaluator,
                                PolicyConfigurationService policyConfigurationService) {
        this.rbacEvaluator = rbacEvaluator;
        this.policyConfigurationService = policyConfigurationService;
    }

    public AccessDecision evaluateTransferApproval(PolicyRequest request) {
        return evaluateTransferDecision(request, TRANSFER_APPROVAL_POLICY);
    }

    public AccessDecision evaluateTransferRejection(PolicyRequest request) {
        return evaluateTransferDecision(request, TRANSFER_REJECTION_POLICY);
    }

    public AccessDecision evaluatePermission(String subject, java.util.Set<String> roles,
                                             java.util.Set<String> scopes, String permission,
                                             String resource, String resourceOwner, String resourceDepartment,
                                             String subjectDepartment, boolean ownerOnly) {
        if (!policyConfigurationService.isActive(BANKING_API_POLICY)) {
            return new AccessDecision(AccessDecision.Outcome.DENY, subject, resource,
                    "POLICY_INACTIVE", BANKING_API_POLICY);
        }
        if (!scopes.contains(permission)) {
            return new AccessDecision(AccessDecision.Outcome.DENY, subject, resource,
                    "SCOPE_NOT_GRANTED", BANKING_API_POLICY);
        }
        if (!rbacEvaluator.hasPermission(roles, permission)) {
            return new AccessDecision(AccessDecision.Outcome.DENY, subject, resource,
                    "ROLE_NOT_PERMITTED", BANKING_API_POLICY);
        }
        boolean administrator = rbacEvaluator.isAdministrator(roles);
        if (resourceOwner != null && !subject.equals(resourceOwner)) {
            if (ownerOnly) {
                return new AccessDecision(AccessDecision.Outcome.DENY, subject, resource,
                        "RESOURCE_OWNER_MISMATCH", BANKING_API_POLICY);
            }
            if (!administrator && !java.util.Objects.equals(subjectDepartment, resourceDepartment)) {
                return new AccessDecision(AccessDecision.Outcome.DENY, subject, resource,
                        "DEPARTMENT_MISMATCH", BANKING_API_POLICY);
            }
        }
        return new AccessDecision(AccessDecision.Outcome.ALLOW, subject, resource,
                "POLICY_MATCH", BANKING_API_POLICY);
    }

    private AccessDecision evaluateTransferDecision(PolicyRequest request, String policy) {
        if (!policyConfigurationService.isActive(policy)) {
            return decision(request, AccessDecision.Outcome.DENY, "POLICY_INACTIVE", policy);
        }
        if (!request.scopes().contains("transfers:approve")) {
            return decision(request, AccessDecision.Outcome.DENY, "SCOPE_NOT_GRANTED", policy);
        }
        if (!rbacEvaluator.hasPermission(request.roles(), "transfers:approve")) {
            return decision(request, AccessDecision.Outcome.DENY, "ROLE_NOT_PERMITTED", policy);
        }
        if (request.resourceOwner() == null) {
            return decision(request, AccessDecision.Outcome.DENY, "RESOURCE_NOT_FOUND", policy);
        }

        boolean administrator = rbacEvaluator.isAdministrator(request.roles());
        if (!administrator && request.subject().equals(request.resourceOwner())) {
            return decision(request, AccessDecision.Outcome.DENY,
                    "SEGREGATION_OF_DUTIES_VIOLATION", policy);
        }
        if (!administrator && !java.util.Objects.equals(request.subjectDepartment(), request.resourceDepartment())) {
            return decision(request, AccessDecision.Outcome.DENY, "DEPARTMENT_MISMATCH", policy);
        }
        if (requiresMfa(request, policy) && !request.authenticationMethods().contains("otp")) {
            return decision(request, AccessDecision.Outcome.STEP_UP, "MFA_REQUIRED", policy);
        }
        return decision(request, AccessDecision.Outcome.ALLOW, "POLICY_MATCH", policy);
    }

    private boolean requiresMfa(PolicyRequest request, String policy) {
        return "HIGH".equals(request.risk()) ||
                request.amount().compareTo(policyConfigurationService.mfaThreshold(policy)) >= 0;
    }

    private static AccessDecision decision(PolicyRequest request, AccessDecision.Outcome outcome,
                                           String reason, String policy) {
        return new AccessDecision(outcome, request.subject(), request.resource(), reason,
                policy);
    }
}
