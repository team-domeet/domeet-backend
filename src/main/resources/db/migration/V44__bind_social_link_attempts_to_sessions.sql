ALTER TABLE social_login_attempts DROP CONSTRAINT social_login_attempts_provider_check;
ALTER TABLE social_login_attempts ADD COLUMN purpose VARCHAR(20) NOT NULL DEFAULT 'LOGIN';
ALTER TABLE social_login_attempts ADD COLUMN session_id UUID REFERENCES user_sessions(id) ON DELETE CASCADE;
ALTER TABLE social_login_attempts ADD CONSTRAINT social_login_attempts_purpose_check CHECK (
    (purpose = 'LOGIN' AND session_id IS NULL AND provider IN ('KAKAO', 'APPLE')) OR
    (purpose IN ('LINK_REAUTH', 'LINK_TARGET') AND session_id IS NOT NULL AND provider IN ('GOOGLE', 'KAKAO'))
);
CREATE INDEX idx_social_login_attempts_session ON social_login_attempts (session_id) WHERE session_id IS NOT NULL;
