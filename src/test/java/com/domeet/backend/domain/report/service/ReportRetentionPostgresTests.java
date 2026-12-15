package com.domeet.backend.domain.report.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class ReportRetentionPostgresTests {
	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private ReportRetentionService retention;

	@Test
	void removesExpiredEvidenceAndImagesWhileKeepingReportsWithRetainedEvidence() {
		long userId = jdbc.sql("INSERT INTO users (status) VALUES ('ACTIVE') RETURNING id")
				.query(Long.class).single();
		long expiredReport = insertReport(userId, 101, -1);
		long extendedReport = insertReport(userId, 102, -1);
		long activeReport = insertReport(userId, 103, 30);
		long expiredEvidence = insertEvidence(expiredReport, -1, null);
		long extendedEvidence = insertEvidence(extendedReport, 5, "법적 보존");
		long activeReportEvidence = insertEvidence(activeReport, -1, null);

		retention.removeExpiredRecords();
		retention.removeExpiredRecords();

		assertThat(jdbc.sql("SELECT id FROM reports WHERE reporter_user_id = :userId")
				.param("userId", userId).query(Long.class).list())
				.containsExactlyInAnyOrder(extendedReport, activeReport);
		assertThat(jdbc.sql("""
				SELECT evidence_id FROM report_evidence_images WHERE evidence_id IN (:ids)
				""").param("ids", java.util.List.of(expiredEvidence, extendedEvidence, activeReportEvidence))
				.query(Long.class).list()).containsExactly(extendedEvidence);
		assertThat(jdbc.sql("SELECT id FROM report_evidence WHERE id IN (:ids)")
				.param("ids", java.util.List.of(expiredEvidence, extendedEvidence, activeReportEvidence))
				.query(Long.class).list()).containsExactly(extendedEvidence);

		jdbc.sql("UPDATE report_evidence SET expires_at = statement_timestamp() WHERE id = :id")
				.param("id", extendedEvidence).update();
		retention.removeExpiredRecords();

		assertThat(jdbc.sql("SELECT id FROM reports WHERE reporter_user_id = :userId")
				.param("userId", userId).query(Long.class).list()).containsExactly(activeReport);
		assertThat(jdbc.sql("SELECT evidence_id FROM report_evidence_images WHERE evidence_id = :id")
				.param("id", extendedEvidence).query(Long.class).optional()).isEmpty();
	}

	private long insertReport(long userId, long targetId, int daysUntilExpiry) {
		return jdbc.sql("""
				INSERT INTO reports (reporter_user_id, target_type, target_id, reason, status, created_at, expires_at)
				VALUES (:userId, 'MESSAGE', :targetId, 'OTHER', 'RECEIVED',
					statement_timestamp() - INTERVAL '366 days',
					statement_timestamp() + :days * INTERVAL '1 day')
				RETURNING id
				""").param("userId", userId).param("targetId", targetId).param("days", daysUntilExpiry)
				.query(Long.class).single();
	}

	private long insertEvidence(long reportId, int daysUntilExpiry, String retentionReason) {
		long evidenceId = jdbc.sql("""
				INSERT INTO report_evidence (report_id, evidence_type, snapshot_data, sequence_no,
					created_at, expires_at, retention_reason)
				VALUES (:reportId, 'CHAT_MESSAGE', '{}', 1, statement_timestamp() - INTERVAL '91 days',
					statement_timestamp() + :days * INTERVAL '1 day', :reason)
				RETURNING id
				""").param("reportId", reportId).param("days", daysUntilExpiry).param("reason", retentionReason)
				.query(Long.class).single();
		jdbc.sql("INSERT INTO report_evidence_images (evidence_id, display_order, data) VALUES (:id, 1, :data)")
				.param("id", evidenceId).param("data", new byte[]{1}).update();
		return evidenceId;
	}
}
