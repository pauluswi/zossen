package com.pswied.zossen.securityoperations;

import com.pswied.zossen.mockidp.session.MockSessionService;
import com.pswied.zossen.serviceidentity.ServiceCertificateManager;
import com.pswied.zossen.ztrust.audit.AuditEvent;
import com.pswied.zossen.ztrust.audit.AuditService;
import com.pswied.zossen.ztrust.audit.RiskLevel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/security-operations/admin")
public class SecurityDashboardController {

    private final AuditService auditService;
    private final MockSessionService sessionService;
    private final ServiceCertificateManager certificateManager;

    public SecurityDashboardController(AuditService auditService, MockSessionService sessionService,
                                       ServiceCertificateManager certificateManager) {
        this.auditService = auditService;
        this.sessionService = sessionService;
        this.certificateManager = certificateManager;
    }

    @GetMapping("/dashboard")
    public DashboardMetrics dashboard() {
        List<AuditEvent> events = auditService.getAuditLogs();
        List<AuditEvent> decisions = events.stream()
                .filter(event -> "ACCESS_DECISION".equals(event.getAction()))
                .toList();
        Instant now = Instant.now();
        List<ServiceCertificateManager.CertificateRecord> certificates = certificateManager.listCertificates();

        return new DashboardMetrics(
                decisions.size(),
                decisions.stream().filter(event -> "ALLOW".equals(event.getResult())).count(),
                decisions.stream().filter(event -> "DENY".equals(event.getResult())).count(),
                sessionService.findAll().stream().filter(session -> session.isActiveAt(now)).count(),
                events.stream().filter(event -> "AUTHENTICATION_FAILURE".equals(event.getAction())).count(),
                certificates.stream().filter(certificate -> "ACTIVE".equals(certificate.status())).count(),
                certificates.stream().filter(certificate -> "EXPIRED".equals(certificate.status())).count(),
                events.stream().filter(event -> event.getRiskLevel() != RiskLevel.INFO).count(),
                now);
    }

    public record DashboardMetrics(long totalRequests, long authorizedRequests, long deniedRequests,
                                   long activeSessions, long failedAuthenticationAttempts,
                                   long activeCertificates, long expiredCertificates,
                                   long highRiskEvents, Instant generatedAt) {
    }
}
