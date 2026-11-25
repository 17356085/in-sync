package com.example.demo.auth.service.recovery;

import org.springframework.data.jpa.repository.JpaRepository;

interface AccountEmailChallengeRepository extends JpaRepository<AccountEmailChallenge, String> {}
