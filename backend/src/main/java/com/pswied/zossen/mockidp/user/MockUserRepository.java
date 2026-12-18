package com.pswied.zossen.mockidp.user;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MockUserRepository extends JpaRepository<MockUser, String> {
}
