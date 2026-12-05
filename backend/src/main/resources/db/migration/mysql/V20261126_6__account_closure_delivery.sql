ALTER TABLE account_closure_jobs
    ADD COLUMN next_attempt_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD COLUMN completed_at TIMESTAMP(6) NULL,
    ADD COLUMN attempt_count INT NOT NULL DEFAULT 0,
    ADD COLUMN lease_id VARCHAR(36) NULL,
    ADD COLUMN leased_until TIMESTAMP(6) NULL,
    ADD INDEX idx_account_closure_ready (completed_at, next_attempt_at, user_id);
