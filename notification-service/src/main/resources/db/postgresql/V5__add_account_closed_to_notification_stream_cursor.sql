ALTER TABLE notification_stream_cursor
    ADD COLUMN account_closed BOOLEAN NOT NULL DEFAULT FALSE;
