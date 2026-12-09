ALTER TABLE group_chat_members
    ADD COLUMN leave_reason VARCHAR(30),
    ADD CONSTRAINT ck_group_chat_member_leave_reason CHECK (
        leave_reason IS NULL OR (left_at IS NOT NULL AND leave_reason IN ('VOLUNTARY', 'GROUP_MEMBERSHIP_ENDED'))
    );
