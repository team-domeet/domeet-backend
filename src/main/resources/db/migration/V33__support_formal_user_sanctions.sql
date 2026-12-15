ALTER TABLE user_sanctions
    DROP CONSTRAINT user_sanctions_type_check,
    DROP CONSTRAINT user_sanctions_status_check,
    DROP CONSTRAINT user_sanctions_check,
    DROP CONSTRAINT user_sanctions_check1,
    ALTER COLUMN ends_at DROP NOT NULL,
    ADD CONSTRAINT user_sanctions_duration_check CHECK (
        (type = 'WARNING' AND ends_at IS NULL)
        OR (type = 'TEMP_RESTRICTION' AND ends_at IS NOT NULL
            AND ends_at > starts_at AND ends_at <= starts_at + INTERVAL '168 hours')
        OR (type = 'SUSPEND_7D' AND ends_at IS NOT NULL AND ends_at = starts_at + INTERVAL '168 hours')
        OR (type = 'SUSPEND_30D' AND ends_at IS NOT NULL AND ends_at = starts_at + INTERVAL '720 hours')
    ),
    ADD CONSTRAINT user_sanctions_state_check CHECK (
        (type = 'WARNING' AND status = 'ISSUED' AND released_at IS NULL
            AND released_by IS NULL AND release_reason IS NULL)
        OR (type <> 'WARNING' AND (
            (status = 'ACTIVE' AND released_at IS NULL AND released_by IS NULL AND release_reason IS NULL)
            OR (status = 'RELEASED' AND released_at IS NOT NULL AND released_by IS NOT NULL AND release_reason IS NOT NULL)
            OR (status = 'EXPIRED' AND released_at IS NOT NULL AND released_at = ends_at
                AND released_by IS NULL AND release_reason IS NULL)
        ))
    );
