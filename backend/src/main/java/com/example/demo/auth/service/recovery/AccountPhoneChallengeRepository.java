package com.example.demo.auth.service.recovery;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AccountPhoneChallengeRepository extends JpaRepository<AccountPhoneChallenge, String> {
    @Modifying
    @Query("delete from AccountPhoneChallenge c where c.expiresAt <= :now")
    int deleteExpired(@Param("now") long now);
}
