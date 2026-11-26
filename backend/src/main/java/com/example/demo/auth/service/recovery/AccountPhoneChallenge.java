package com.example.demo.auth.service.recovery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** A server-side Cognito session for one sensitive account operation. */
@Entity
@Table(name = "account_phone_challenges",
        uniqueConstraints = @UniqueConstraint(name = "uk_account_phone_challenge_scope",
                columnNames = {"user_id", "purpose"}))
class AccountPhoneChallenge {
    @Id
    @Column(name = "challenge_key", length = 64)
    String key;

    @Column(name = "user_id", nullable = false)
    Long userId;

    @Column(name = "purpose", nullable = false, length = 16)
    String purpose;

    @Column(name = "operation_id", nullable = false, length = 36)
    String operationId;

    @Column(name = "contact_stamp", nullable = false, length = 64)
    String contactStamp;

    @Column(name = "credential_stamp", nullable = false, length = 64)
    String credentialStamp;

    @Column(name = "provider_session", nullable = false, length = 2048)
    String providerSession;

    @Column(name = "expires_at", nullable = false)
    long expiresAt;

    @Column(name = "remaining_attempts", nullable = false)
    int remainingAttempts;

    protected AccountPhoneChallenge() {}

    AccountPhoneChallenge(String key, Long userId, String purpose, String operationId, String contactStamp,
            String credentialStamp, String providerSession, long expiresAt, int remainingAttempts) {
        this.key = key;
        this.userId = userId;
        this.purpose = purpose;
        this.operationId = operationId;
        this.contactStamp = contactStamp;
        this.credentialStamp = credentialStamp;
        this.providerSession = providerSession;
        this.expiresAt = expiresAt;
        this.remainingAttempts = remainingAttempts;
    }
}
