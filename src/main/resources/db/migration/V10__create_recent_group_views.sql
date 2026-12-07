CREATE TABLE recent_group_views (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    group_id BIGINT NOT NULL REFERENCES groups (id) ON DELETE CASCADE,
    viewed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, group_id)
);

CREATE INDEX idx_recent_group_views_user_viewed ON recent_group_views (user_id, viewed_at DESC, group_id DESC);
CREATE INDEX idx_recent_group_views_expiration ON recent_group_views (viewed_at);
