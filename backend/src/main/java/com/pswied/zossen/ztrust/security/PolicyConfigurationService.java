package com.pswied.zossen.ztrust.security;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PolicyConfigurationService {

    private final Map<String, PolicyConfiguration> policies = new ConcurrentHashMap<>(Map.of(
            PolicyDecisionEngine.TRANSFER_APPROVAL_POLICY,
            new PolicyConfiguration(PolicyDecisionEngine.TRANSFER_APPROVAL_POLICY, true,
                    new BigDecimal("10000.00"),
                    "Enforces transfer scope, role, segregation of duties, department, and step-up MFA."),
            PolicyDecisionEngine.TRANSFER_REJECTION_POLICY,
            new PolicyConfiguration(PolicyDecisionEngine.TRANSFER_REJECTION_POLICY, true,
                    new BigDecimal("10000.00"),
                    "Enforces transfer scope, role, segregation of duties, department, and step-up MFA."),
            PolicyDecisionEngine.BANKING_API_POLICY,
            new PolicyConfiguration(PolicyDecisionEngine.BANKING_API_POLICY, true, null,
                    "Enforces API scope, role permissions, resource ownership, and department access.")
    ));

    public java.util.List<PolicyConfiguration> listPolicies() {
        return policies.values().stream()
                .sorted(Comparator.comparing(PolicyConfiguration::policyName))
                .toList();
    }

    public PolicyConfiguration getPolicy(String policyName) {
        PolicyConfiguration configuration = policies.get(policyName);
        if (configuration == null) {
            throw new IllegalArgumentException("Unknown policy");
        }
        return configuration;
    }

    public synchronized PolicyConfiguration updatePolicy(String policyName, Boolean active,
                                                         BigDecimal mfaThreshold) {
        PolicyConfiguration current = getPolicy(policyName);
        if (active == null && mfaThreshold == null) {
            throw new IllegalArgumentException("At least one policy setting must be supplied");
        }
        if (mfaThreshold != null && current.mfaThreshold() == null) {
            throw new IllegalArgumentException("This policy does not use an MFA threshold");
        }
        if (mfaThreshold != null && (mfaThreshold.compareTo(BigDecimal.ZERO) <= 0 ||
                mfaThreshold.compareTo(new BigDecimal("1000000000.00")) > 0)) {
            throw new IllegalArgumentException("MFA threshold must be greater than zero and at most 1,000,000,000");
        }
        PolicyConfiguration updated = new PolicyConfiguration(policyName,
                active == null ? current.active() : active,
                mfaThreshold == null ? current.mfaThreshold() : mfaThreshold,
                current.description(), Instant.now());
        policies.put(policyName, updated);
        return updated;
    }

    public boolean isActive(String policyName) {
        return getPolicy(policyName).active();
    }

    public BigDecimal mfaThreshold(String policyName) {
        return getPolicy(policyName).mfaThreshold();
    }

    public record PolicyConfiguration(String policyName, boolean active, BigDecimal mfaThreshold,
                                      String description, Instant updatedAt) {
        public PolicyConfiguration(String policyName, boolean active, BigDecimal mfaThreshold,
                                   String description) {
            this(policyName, active, mfaThreshold, description, Instant.now());
        }
    }
}
