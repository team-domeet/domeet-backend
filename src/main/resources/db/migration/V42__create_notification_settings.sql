ALTER TABLE users ADD COLUMN push_enabled BOOLEAN NOT NULL DEFAULT true;

CREATE TABLE chat_notification_settings (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    chat_room_id BIGINT NOT NULL REFERENCES group_chat_rooms (id) ON DELETE CASCADE,
    push_muted BOOLEAN NOT NULL DEFAULT false,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, chat_room_id)
);

CREATE INDEX idx_chat_notification_settings_room ON chat_notification_settings (chat_room_id);
