ALTER TABLE users ADD COLUMN profile_photo_cleanup_pending BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_users_withdrawal_photo_cleanup ON users (updated_at, id)
    WHERE status = 'WITHDRAWN' AND profile_photo_cleanup_pending;
