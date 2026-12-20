package com.pswied.zossen.ztrust.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PersistedAuditEventRepository extends JpaRepository<PersistedAuditEvent, Long> {

    List<PersistedAuditEvent> findAllByOrderBySequenceAsc();
}
