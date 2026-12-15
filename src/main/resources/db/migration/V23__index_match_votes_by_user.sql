ALTER TABLE group_chat_members
    ADD COLUMN IF NOT EXISTS leave_reason VARCHAR(30);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'ck_group_chat_member_leave_reason'
          AND conrelid = 'group_chat_members'::regclass
    ) THEN
        ALTER TABLE group_chat_members
            ADD CONSTRAINT ck_group_chat_member_leave_reason CHECK (
                leave_reason IS NULL OR (left_at IS NOT NULL AND leave_reason IN ('VOLUNTARY', 'GROUP_MEMBERSHIP_ENDED'))
            );
    END IF;
END
$$;

CREATE INDEX IF NOT EXISTS idx_match_votes_user_id_vote_group_id
    ON match_votes (user_id, match_vote_group_id);
