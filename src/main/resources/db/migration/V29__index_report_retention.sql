CREATE INDEX idx_report_evidence_expiration ON report_evidence (expires_at, id);
CREATE INDEX idx_reports_expiration ON reports (expires_at, id);
