CREATE TABLE region_adjacencies (
    region_code VARCHAR(20) NOT NULL REFERENCES regions(code),
    adjacent_region_code VARCHAR(20) NOT NULL REFERENCES regions(code),
    PRIMARY KEY (region_code, adjacent_region_code),
    CHECK (region_code < adjacent_region_code)
);

CREATE INDEX idx_region_adjacencies_reverse ON region_adjacencies (adjacent_region_code, region_code);
CREATE INDEX idx_notifications_unread_expiry ON notifications (user_id, expires_at) WHERE read_at IS NULL;
