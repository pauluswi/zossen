package com.pswied.zossen.ztrust.security;

public record AccessDecision(
        Outcome decision,
        String subject,
        String resource,
        String reason,
        String policy
) {
    public enum Outcome {
        ALLOW,
        DENY,
        STEP_UP
    }
}
