package com.pswied.zossen.mockidp.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MockRefreshTokenRepository extends JpaRepository<MockRefreshToken, String> {

    @Modifying
    @Query("UPDATE MockRefreshToken token SET token.revokedAt = :revokedAt " +
            "WHERE token.tokenHash = :tokenHash AND token.revokedAt IS NULL")
    int revokeIfActive(@Param("tokenHash") String tokenHash, @Param("revokedAt") java.time.Instant revokedAt);
}
