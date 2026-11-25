package com.example.demo.auth.service.recovery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "account_email_challenges")
class AccountEmailChallenge {
    @Id
    @Column(name = "challenge_key", length = 64)
    String key;

    @Column(name = "contact_stamp", nullable = false, length = 64)
    String contactStamp;

    @Column(name = "credential_stamp", nullable = false, length = 64)
    String credentialStamp;

    @Column(name = "code_mac", nullable = false, length = 64)
    String codeMac;

    @Column(name = "expires_at", nullable = false)
    long expiresAt;

    @Column(name = "remaining_attempts", nullable = false)
    int remainingAttempts;

    protected AccountEmailChallenge() {}

    AccountEmailChallenge(String key, String contactStamp, String credentialStamp, String codeMac, long expiresAt,
            int remainingAttempts) {
        this.key = key;
        this.contactStamp = contactStamp;
        this.credentialStamp = credentialStamp;
        this.codeMac = codeMac;
        this.expiresAt = expiresAt;
        this.remainingAttempts = remainingAttempts;
    }
}
