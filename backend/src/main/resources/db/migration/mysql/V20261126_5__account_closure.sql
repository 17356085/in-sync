ALTER TABLE users ADD COLUMN closed_at TIMESTAMP(6) NULL;

-- The account is disabled in the same transaction that records required cleanup.
-- A retained account row preserves author and moderation references.
CREATE TABLE account_closure_jobs (
    user_id BIGINT NOT NULL PRIMARY KEY,
    requested_at TIMESTAMP(6) NOT NULL,
    chat_completed_at TIMESTAMP(6) NULL,
    notification_completed_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_account_closure_user FOREIGN KEY (user_id) REFERENCES users(id)
);
