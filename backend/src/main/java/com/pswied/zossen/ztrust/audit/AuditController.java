package com.pswied.zossen.ztrust.audit;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/ztrust/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping("/logs")
    public ResponseEntity<List<AuditEvent>> getAuditLogs(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String correlationId,
            @RequestParam(required = false) String riskLevel) {
        List<AuditEvent> events = auditService.getAuditLogs().stream()
                .filter(event -> containsIgnoreCase(event.getActor(), actor))
                .filter(event -> containsIgnoreCase(event.getAction(), action))
                .filter(event -> correlationId == null || correlationId.isBlank() ||
                        correlationId.equals(event.getCorrelationId()))
                .filter(event -> riskLevel == null || riskLevel.isBlank() ||
                        riskLevel.equalsIgnoreCase(event.getRiskLevel().name()))
                .toList();
        return ResponseEntity.ok(events);
    }

    @GetMapping("/verify")
    public ResponseEntity<Map<String, Object>> verifyAuditChain() {
        boolean isValid = auditService.verifyChain();
        if (isValid) {
            return ResponseEntity.ok(Map.of(
                "status", "INTEGRITY_VERIFIED",
                "message", "The audit chain is valid. No tampering detected."
            ));
        } else {
            return ResponseEntity.status(409).body(Map.of(
                "status", "TAMPER_DETECTED",
                "message", "The audit chain has been compromised!"
            ));
        }
    }

    private static boolean containsIgnoreCase(String value, String filter) {
        return filter == null || filter.isBlank() ||
                value.toLowerCase(java.util.Locale.ROOT).contains(filter.toLowerCase(java.util.Locale.ROOT));
    }
}
