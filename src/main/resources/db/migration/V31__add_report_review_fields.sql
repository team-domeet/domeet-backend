ALTER TABLE reports
    ADD COLUMN assigned_admin_id BIGINT REFERENCES admin_accounts(id),
    ADD COLUMN resolution VARCHAR(30),
    ADD COLUMN resolved_at TIMESTAMPTZ;
