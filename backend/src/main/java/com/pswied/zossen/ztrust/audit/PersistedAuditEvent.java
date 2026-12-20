package com.pswied.zossen.ztrust.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "audit_events")
public class PersistedAuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long sequence;

    @Column(name = "event_id", nullable = false, unique = true, length = 36)
    private String eventId;

    @Column(name = "event_timestamp", nullable = false)
    private Instant timestamp;

    @Column(nullable = false)
    private String actor;

    @Column(nullable = false)
    private String action;

    @Column(name = "resource_id", nullable = false)
    private String resourceId;

    @Column(nullable = false)
    private String result;

    @Lob
    private String details;

    @Column(name = "correlation_id", length = 128)
    private String correlationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false)
    private RiskLevel riskLevel;

    @Column(name = "event_hash", nullable = false, length = 64)
    private String hash;

    @Column(name = "previous_hash", nullable = false, length = 64)
    private String previousHash;

    protected PersistedAuditEvent() {
    }

    public PersistedAuditEvent(AuditEvent event) {
        eventId = event.getId();
        timestamp = event.getTimestamp();
        actor = event.getActor();
        action = event.getAction();
        resourceId = event.getResourceId();
        result = event.getResult();
        details = event.getDetails();
        correlationId = event.getCorrelationId();
        riskLevel = event.getRiskLevel();
        hash = event.getHash();
        previousHash = event.getPreviousHash();
    }

    public AuditEvent toAuditEvent() {
        AuditEvent event = new AuditEvent(eventId, timestamp, actor, action, resourceId, result,
                details, correlationId, riskLevel, previousHash);
        event.setHash(hash);
        return event;
    }
}
