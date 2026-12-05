package com.example.demo.auth.session;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {
    List<AuthSession> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);

    boolean existsByIdAndUserId(String id, Long userId);

    @Modifying
    @Query("UPDATE AuthSession s SET s.revokedAt = :revokedAt "
            + "WHERE s.id = :id AND s.userId = :userId AND s.revokedAt IS NULL")
    int revokeIfOwned(@Param("id") String id, @Param("userId") Long userId,
            @Param("revokedAt") Instant revokedAt);

    @Query("SELECT s.id FROM AuthSession s "
            + "WHERE s.expiresAt < :cutoff "
            + "AND (s.revokedAt IS NULL OR s.revokedAt < :cutoff) "
            + "ORDER BY s.expiresAt ASC")
    List<String> findCleanupIds(@Param("cutoff") Instant cutoff, Pageable pageable);
}
