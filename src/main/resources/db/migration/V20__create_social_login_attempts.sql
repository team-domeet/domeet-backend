CREATE TABLE social_login_attempts (
    id UUID PRIMARY KEY,
    provider VARCHAR(20) NOT NULL CHECK (provider IN ('KAKAO', 'APPLE')),
    nonce_hash BYTEA NOT NULL CHECK (octet_length(nonce_hash) = 32),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL CHECK (expires_at > created_at),
    used_at TIMESTAMPTZ CHECK (used_at >= created_at AND used_at < expires_at)
);

CREATE INDEX idx_social_login_attempts_expiry ON social_login_attempts (expires_at);
