package com.pswied.zossen.mockidp.session;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MockSessionRepository extends JpaRepository<MockSession, String> {
    List<MockSession> findAllByUsernameOrderByCreatedAtDesc(String username);
}
