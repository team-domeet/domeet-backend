CREATE TABLE user_group_contexts (
    user_id BIGINT PRIMARY KEY REFERENCES users (id),
    group_id BIGINT NOT NULL REFERENCES groups (id),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_user_group_contexts_group_id ON user_group_contexts (group_id);
