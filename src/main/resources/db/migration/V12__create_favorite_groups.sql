CREATE TABLE favorite_groups (
	user_id BIGINT NOT NULL REFERENCES users (id),
	group_id BIGINT NOT NULL REFERENCES groups (id),
	created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
	PRIMARY KEY (user_id, group_id)
);

CREATE INDEX idx_favorite_groups_group_id ON favorite_groups (group_id);
CREATE INDEX idx_favorite_groups_user_created ON favorite_groups (user_id, created_at DESC, group_id DESC);
