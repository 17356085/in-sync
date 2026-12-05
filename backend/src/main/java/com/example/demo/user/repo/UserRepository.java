package com.example.demo.user.repo;

import com.example.demo.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id AND u.closedAt IS NULL")
    java.util.Optional<User> findByIdForInteraction(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id AND u.closedAt IS NULL")
    java.util.Optional<User> findByIdForAccountUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id AND u.closedAt IS NOT NULL")
    java.util.Optional<User> findClosedForCleanup(@Param("id") Long id);

    @Query("SELECT u.authVersion FROM User u WHERE u.id = :id AND u.closedAt IS NULL")
    java.util.Optional<Long> findAuthVersionById(@Param("id") Long id);

    @Query("SELECT u.id FROM User u WHERE LOWER(u.email) = :normalizedEmail")
    java.util.List<Long> findIdsByNormalizedEmail(@Param("normalizedEmail") String normalizedEmail);

    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    boolean existsByPhone(String phone);
    java.util.Optional<User> findByUsername(String username);
    java.util.Optional<User> findByEmail(String email);
    java.util.List<User> findAllByEmailIgnoreCase(String email);
    java.util.Optional<User> findByPhone(String phone);

    @Query("SELECT u FROM User u WHERE u.closedAt IS NULL AND (:q IS NULL OR LOWER(u.username) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(u.email) LIKE LOWER(CONCAT('%', :q, '%')) OR LOWER(u.phone) LIKE LOWER(CONCAT('%', :q, '%'))) ORDER BY u.createdAt DESC")
    Page<User> search(String q, Pageable pageable);

    @Query("""
            SELECT u FROM User u
            WHERE u.closedAt IS NULL AND (:q IS NULL
                OR (:includeUsername = true AND LOWER(u.username) LIKE LOWER(CONCAT('%', :q, '%')))
                OR (:includeNickname = true AND EXISTS (
                    SELECT 1 FROM com.example.demo.user.entity.UserProfile up
                    WHERE up.userId = u.id AND LOWER(up.nickname) LIKE LOWER(CONCAT('%', :q, '%')))))
              AND (:viewerId IS NULL OR (
                NOT EXISTS (SELECT 1 FROM SocialBlock b WHERE b.blockerId = :viewerId AND b.blockedId = u.id)
                AND NOT EXISTS (SELECT 1 FROM SocialBlock b WHERE b.blockedId = :viewerId AND b.blockerId = u.id)
              ))
            ORDER BY u.createdAt DESC
            """)
    Page<User> searchPublic(String q, boolean includeUsername, boolean includeNickname, Long viewerId, Pageable pageable);

    default Page<User> searchPublic(String q, boolean includeUsername, boolean includeNickname, Pageable pageable) {
        return searchPublic(q, includeUsername, includeNickname, null, pageable);
    }
}
