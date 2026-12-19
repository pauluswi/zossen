package com.pswied.zossen.ztrust.security;

import org.springframework.http.HttpStatus;

public class PolicyDecisionException extends RuntimeException {

    private final AccessDecision accessDecision;

    public PolicyDecisionException(AccessDecision accessDecision) {
        super(accessDecision.reason());
        this.accessDecision = accessDecision;
    }

    public AccessDecision getAccessDecision() {
        return accessDecision;
    }

    public HttpStatus getHttpStatus() {
        return accessDecision.decision() == AccessDecision.Outcome.STEP_UP
                ? HttpStatus.PRECONDITION_REQUIRED
                : HttpStatus.FORBIDDEN;
    }
}
