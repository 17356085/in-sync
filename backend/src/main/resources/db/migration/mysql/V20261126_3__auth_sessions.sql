-- Persist only the metadata needed to revoke and display access-token sessions.
-- The JWT sid itself is a random, signed identifier; token material and PII are
-- deliberately not stored here.
CREATE TABLE auth_sessions (
    id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    auth_version BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    device_label VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_auth_sessions_user_created (user_id, created_at),
    KEY idx_auth_sessions_expiry (expires_at),
    CONSTRAINT fk_auth_sessions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
