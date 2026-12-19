CREATE TABLE chat_view_presence (
    session_id UUID PRIMARY KEY REFERENCES user_sessions (id) ON DELETE CASCADE,
    participant_id BIGINT NOT NULL REFERENCES group_chat_members (id) ON DELETE CASCADE,
    view_id UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_chat_view_presence_participant ON chat_view_presence (participant_id, expires_at);
