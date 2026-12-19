package com.pswied.zossen.ztrust.security;

import java.math.BigDecimal;
import java.util.Set;

public record PolicyRequest(
        String subject,
        Set<String> roles,
        Set<String> scopes,
        Set<String> authenticationMethods,
        String subjectDepartment,
        String resource,
        String resourceOwner,
        String resourceDepartment,
        BigDecimal amount,
        String risk
) {
}
