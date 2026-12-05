CREATE TABLE account_email_challenges (
    challenge_key VARCHAR(64) NOT NULL PRIMARY KEY,
    contact_stamp VARCHAR(64) NOT NULL,
    credential_stamp VARCHAR(64) NOT NULL,
    code_mac VARCHAR(64) NOT NULL,
    expires_at BIGINT NOT NULL,
    remaining_attempts INT NOT NULL
);
