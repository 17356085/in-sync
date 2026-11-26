CREATE TABLE account_phone_changes (
    user_id BIGINT NOT NULL PRIMARY KEY,
    operation_id VARCHAR(36) NOT NULL,
    contact_stamp VARCHAR(64) NOT NULL,
    credential_stamp VARCHAR(64) NOT NULL,
    provider_session VARCHAR(2048) NOT NULL,
    expires_at BIGINT NOT NULL,
    remaining_attempts INT NOT NULL,
    KEY idx_account_phone_changes_expiry (expires_at)
);
