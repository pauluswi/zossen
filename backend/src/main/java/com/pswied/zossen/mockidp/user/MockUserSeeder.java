package com.pswied.zossen.mockidp.user;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;

@Configuration
public class MockUserSeeder {

    @Bean
    ApplicationRunner seedMockUsers(MockUserRepository users, PasswordEncoder passwordEncoder) {
        return args -> {
            List<MockUser> demoUsers = List.of(
                    demoUser(passwordEncoder, "alice", "BANK_TELLER", "BRANCH", false),
                    demoUser(passwordEncoder, "bob", "BANK_SUPERVISOR", "OPERATIONS", true),
                    demoUser(passwordEncoder, "charlie", "BANK_AUDITOR", "COMPLIANCE", false),
                    demoUser(passwordEncoder, "david", "BANK_ADMIN", "IT_SECURITY", true),
                    demoUser(passwordEncoder, "eve", "FRAUD_ANALYST", "RISK", false),
                    demoUser(passwordEncoder, "simulation-user", "BANK_TELLER", "BRANCH", false)
            );
            for (MockUser user : demoUsers) {
                if (!users.existsById(user.getUsername())) {
                    users.save(user);
                }
            }
        };
    }

    private static MockUser demoUser(PasswordEncoder passwordEncoder, String username, String role,
                                     String department, boolean mfaEnabled) {
        return new MockUser(username, passwordEncoder.encode("DemoPass123!"), role,
                department, mfaEnabled, Instant.now());
    }
}
