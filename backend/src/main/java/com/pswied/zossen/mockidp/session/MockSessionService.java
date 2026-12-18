package com.pswied.zossen.mockidp.session;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class MockSessionService {

    private final MockSessionRepository sessionRepository;

    public MockSessionService(MockSessionRepository sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    @Transactional
    public MockSession create(String username, Instant expiresAt) {
        MockSession session = new MockSession(
                UUID.randomUUID().toString(), username, Instant.now(), expiresAt);
        return sessionRepository.save(session);
    }

    @Transactional
    public boolean revoke(String sessionId) {
        return sessionRepository.findById(sessionId)
                .map(session -> {
                    if (session.getRevokedAt() == null) {
                        session.setRevokedAt(Instant.now());
                        sessionRepository.save(session);
                    }
                    return true;
                })
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public boolean isActive(String sessionId, String username) {
        return sessionRepository.findById(sessionId)
                .map(session -> session.getUsername().equals(username) && session.isActiveAt(Instant.now()))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public List<MockSession> findAll() {
        return sessionRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<MockSession> findByUsername(String username) {
        return sessionRepository.findAllByUsernameOrderByCreatedAtDesc(username);
    }

    @Transactional(readOnly = true)
    public boolean belongsTo(String sessionId, String username) {
        return sessionRepository.findById(sessionId)
                .map(session -> session.getUsername().equals(username))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public MockSession findById(String sessionId) {
        return sessionRepository.findById(sessionId).orElse(null);
    }
}
