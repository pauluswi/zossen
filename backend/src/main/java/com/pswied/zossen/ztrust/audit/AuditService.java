package com.pswied.zossen.ztrust.audit;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Responsible for recording immutable audit logs for all security-critical actions.
 * Implements Hash Chaining to ensure tamper-evidence.
 */
@Service
public class AuditService {

    private static final Logger logger = LoggerFactory.getLogger("AUDIT_LOG");
    private final RiskClassifier riskClassifier;
    private final PersistedAuditEventRepository eventRepository;
    private static final String GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000";
    private String lastHash = GENESIS_HASH;

    public AuditService(RiskClassifier riskClassifier, PersistedAuditEventRepository eventRepository) {
        this.riskClassifier = riskClassifier;
        this.eventRepository = eventRepository;
    }

    @PostConstruct
    public synchronized void initialize() {
        List<PersistedAuditEvent> persistedEvents = eventRepository.findAllByOrderBySequenceAsc();
        if (persistedEvents.isEmpty()) {
            createInitialMockData();
        } else {
            lastHash = persistedEvents.getLast().toAuditEvent().getHash();
        }
    }

    private void createInitialMockData() {
        // CRITICAL Event
        createAndStoreEvent("user", "RBAC_DENIED", "025093000003", "FAILURE", "User with roles [ROLE_USER] attempted approval.");
        
        // WARNING Event
        createAndStoreEvent("supervisor", "EXECUTE_APPROVAL", "025093000002", "FAILURE", "Core banking timeout");

        // INFO Event
        createAndStoreEvent("supervisor", "LOGIN", "N/A", "SUCCESS", "User authenticated successfully");
    }

    public AuditEvent logTransaction(String actor, String action, String resourceId, String result, String details) {
        return createAndStoreEvent(actor, action, resourceId, result, details);
    }

    public AuditEvent logSecurityEvent(String actor, String eventType, String details) {
        return createAndStoreEvent(actor, eventType, "N/A", "FAILURE", details);
    }

    private synchronized AuditEvent createAndStoreEvent(String actor, String action, String resourceId,
                                                        String result, String details) {
        RiskLevel risk = riskClassifier.classify(action, result);
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();

        AuditEvent event = new AuditEvent(id, now, actor, action, resourceId, result, details,
                MDC.get("correlationId"), risk, lastHash);
        
        // Calculate Hash: SHA256(id + timestamp + actor + action + result + prevHash)
        String signature = calculateHash(event);
        event.setHash(signature);
        
        eventRepository.saveAndFlush(new PersistedAuditEvent(event));
        lastHash = signature;

        // Log to console/file as well
        logger.info("AUDIT_EVENT | id={} | time={} | risk={} | actor={} | action={} | hash={}",
                id, now, risk, actor, action, signature);
        return event;
    }

    private String calculateHash(AuditEvent event) {
        try {
            String data = event.getId() + event.getTimestamp().toString() + event.getActor() +
                          event.getAction() + event.getResult() +
                          java.util.Objects.toString(event.getCorrelationId(), "") + event.getPreviousHash();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encodedhash = digest.digest(data.getBytes(StandardCharsets.UTF_8));
            return bytesToHex(encodedhash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not found", e);
        }
    }

    private static String bytesToHex(byte[] hash) {
        StringBuilder hexString = new StringBuilder(2 * hash.length);
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) {
                hexString.append('0');
            }
            hexString.append(hex);
        }
        return hexString.toString();
    }

    public synchronized List<AuditEvent> getAuditLogs() {
        return eventRepository.findAllByOrderBySequenceAsc().stream()
                .map(PersistedAuditEvent::toAuditEvent)
                .toList();
    }

    /**
     * Verifies the integrity of the entire audit chain.
     * @return true if the chain is valid, false otherwise.
     */
    public synchronized boolean verifyChain() {
        String previousHash = GENESIS_HASH;
        for (PersistedAuditEvent persistedEvent : eventRepository.findAllByOrderBySequenceAsc()) {
            AuditEvent event = persistedEvent.toAuditEvent();
            // Check if the previous hash matches the one stored in the current event
            if (!event.getPreviousHash().equals(previousHash)) {
                logger.error("Chain tamper detected! Event ID: {}. Expected previous hash: {}, but got: {}",
                        event.getId(), previousHash, event.getPreviousHash());
                return false;
            }

            // Recalculate the hash of the current event and check if it matches the stored hash
            String recalculatedHash = calculateHash(event);
            if (!event.getHash().equals(recalculatedHash)) {
                logger.error("Chain tamper detected! Event ID: {}. Hash mismatch. Stored: {}, Recalculated: {}",
                        event.getId(), event.getHash(), recalculatedHash);
                return false;
            }

            // Move to the next link in the chain
            previousHash = event.getHash();
        }
        logger.info("Audit chain verification successful. No tampering detected.");
        return true;
    }
}
