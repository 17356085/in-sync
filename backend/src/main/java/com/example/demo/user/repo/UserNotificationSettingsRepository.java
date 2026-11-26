package com.example.demo.user.repo;

import com.example.demo.user.entity.UserNotificationSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserNotificationSettingsRepository extends JpaRepository<UserNotificationSettings, Long> {
    @Query("SELECT CASE WHEN COUNT(u) > 0 THEN true ELSE false END FROM User u WHERE u.id = :userId AND u.closedAt IS NOT NULL")
    boolean isClosedAccount(@Param("userId") Long userId);
}
