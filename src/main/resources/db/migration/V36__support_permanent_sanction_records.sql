ALTER TABLE user_sanctions DROP CONSTRAINT user_sanctions_duration_check,
    ADD CONSTRAINT user_sanctions_duration_check CHECK (
        (type IN ('WARNING', 'PERMANENT') AND ends_at IS NULL)
        OR (type = 'TEMP_RESTRICTION' AND ends_at IS NOT NULL
            AND ends_at > starts_at AND ends_at <= starts_at + INTERVAL '168 hours')
        OR (type = 'SUSPEND_7D' AND ends_at IS NOT NULL AND ends_at = starts_at + INTERVAL '168 hours')
        OR (type = 'SUSPEND_30D' AND ends_at IS NOT NULL AND ends_at = starts_at + INTERVAL '720 hours')
    );
