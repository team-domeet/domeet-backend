ALTER TABLE chat_messages
    ALTER COLUMN content DROP NOT NULL,
    ADD COLUMN is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_chat_messages_deletion_state CHECK (
        (NOT is_deleted AND content IS NOT NULL AND deleted_at IS NULL)
        OR (is_deleted AND content IS NULL AND deleted_at IS NOT NULL AND deleted_at >= created_at)
    );
