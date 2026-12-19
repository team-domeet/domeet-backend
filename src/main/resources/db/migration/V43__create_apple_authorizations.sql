CREATE TABLE apple_authorizations (
    subject_key VARCHAR(64) PRIMARY KEY,
    encrypted_token BYTEA,
    updated_at TIMESTAMPTZ NOT NULL,
    revoke_requested_at TIMESTAMPTZ,
    available_at TIMESTAMPTZ,
    lease_id UUID,
    revoked_at TIMESTAMPTZ,
    CHECK ((revoked_at IS NULL AND encrypted_token IS NOT NULL)
        OR (revoked_at IS NOT NULL AND encrypted_token IS NULL)),
    CHECK ((revoke_requested_at IS NULL AND available_at IS NULL AND lease_id IS NULL)
        OR (revoke_requested_at IS NOT NULL AND available_at IS NOT NULL AND revoked_at IS NULL))
);

CREATE INDEX idx_apple_authorizations_pending ON apple_authorizations (available_at) WHERE revoke_requested_at IS NOT NULL;
