CREATE TABLE account_phone_challenges (
    challenge_key VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    purpose VARCHAR(16) NOT NULL,
    operation_id VARCHAR(36) NOT NULL,
    contact_stamp VARCHAR(64) NOT NULL,
    credential_stamp VARCHAR(64) NOT NULL,
    provider_session VARCHAR(2048) NOT NULL,
    expires_at BIGINT NOT NULL,
    remaining_attempts INT NOT NULL,
    UNIQUE KEY uk_account_phone_challenge_scope (user_id, purpose),
    KEY idx_account_phone_challenges_expiry (expires_at)
);
