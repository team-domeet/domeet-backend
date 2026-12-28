CREATE TABLE user_blocks (
	blocker_user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
	blocked_user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
	created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
	PRIMARY KEY (blocker_user_id, blocked_user_id),
	CONSTRAINT ck_user_blocks_not_self CHECK (blocker_user_id <> blocked_user_id)
);

CREATE INDEX idx_user_blocks_blocked ON user_blocks (blocked_user_id);
CREATE INDEX idx_user_blocks_blocker_created ON user_blocks (blocker_user_id, created_at DESC, blocked_user_id DESC);
