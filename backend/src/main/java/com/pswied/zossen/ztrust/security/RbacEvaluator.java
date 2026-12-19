package com.pswied.zossen.ztrust.security;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
public class RbacEvaluator {

    private static final Map<String, Set<String>> ROLE_PERMISSIONS = Map.of(
            "ROLE_BANK_TELLER", Set.of("accounts:read", "transfers:read", "transfers:create", "transfers:approve"),
            "ROLE_BANK_SUPERVISOR", Set.of("accounts:read", "transfers:read", "transfers:approve"),
            "ROLE_BANK_ADMIN", Set.of("accounts:read", "transfers:read", "transfers:create",
                    "transfers:approve", "audit:read", "users:manage"),
            "ROLE_ADMIN", Set.of("accounts:read", "transfers:read", "transfers:create",
                    "transfers:approve", "audit:read", "users:manage"),
            "ROLE_SUPERVISOR", Set.of("accounts:read", "transfers:read", "transfers:approve"),
            "ROLE_BANK_AUDITOR", Set.of("accounts:read", "transfers:read", "audit:read"),
            "ROLE_FRAUD_ANALYST", Set.of("accounts:read", "transfers:read", "audit:read")
    );

    public boolean hasPermission(Set<String> roles, String permission) {
        return roles.stream()
                .map(ROLE_PERMISSIONS::get)
                .filter(java.util.Objects::nonNull)
                .anyMatch(permissions -> permissions.contains(permission));
    }

    public boolean isAdministrator(Set<String> roles) {
        return roles.contains("ROLE_BANK_ADMIN") || roles.contains("ROLE_ADMIN");
    }
}
