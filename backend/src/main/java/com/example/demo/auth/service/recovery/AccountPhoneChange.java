package com.example.demo.auth.service.recovery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "account_phone_changes")
class AccountPhoneChange {
    @Id
    @Column(name = "user_id")
    Long userId;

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

    protected AccountPhoneChange() {}

    AccountPhoneChange(Long userId, String operationId, String contactStamp, String credentialStamp,
            String providerSession, long expiresAt, int remainingAttempts) {
        this.userId = userId;
        this.operationId = operationId;
        this.contactStamp = contactStamp;
        this.credentialStamp = credentialStamp;
        this.providerSession = providerSession;
        this.expiresAt = expiresAt;
        this.remainingAttempts = remainingAttempts;
    }
}
