package com.domeet.backend.domain.admin.repository;

import com.domeet.backend.domain.admin.entity.SanctionAppeal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SanctionAppealRepository extends JpaRepository<SanctionAppeal, Long> {
	String APPEAL_FIELDS = """
			SELECT a.id, a.sanction_id AS "sanctionId", a.user_id AS "userId", a.reason,
				CASE WHEN a.status <> 'COMPLETED' AND a.due_at <= statement_timestamp()
					THEN 'DELAYED' ELSE a.status END AS status,
				a.due_at AS "dueAt", a.reviewer_admin_id AS "reviewerId", s.admin_id AS "originalAdminId",
				s.type AS "sanctionType", s.reason AS "sanctionReason", s.status AS "sanctionStatus",
				s.starts_at AS "sanctionStartsAt", s.ends_at AS "sanctionEndsAt", s.report_id AS "reportId",
				a.extended_at IS NOT NULL AS extended,
				a.result, a.decision_reason AS "decisionReason", a.created_at AS "createdAt",
				EXISTS (SELECT 1 FROM appeal_attachments file WHERE file.appeal_id = a.id
					AND file.expires_at > statement_timestamp()) AS "hasAttachment"
			FROM sanction_appeals a JOIN user_sanctions s ON s.id = a.sanction_id
			""";

	@Query(value = """
			SELECT EXISTS (SELECT 1 FROM user_sanctions
				WHERE id = :sanctionId AND user_id = :userId AND notified_at <= statement_timestamp()
					AND notified_at + INTERVAL '336 hours' > statement_timestamp()
					AND (type IN ('WARNING','PERMANENT') OR (type IN ('SUSPEND_7D','SUSPEND_30D')
						AND status = 'ACTIVE' AND ends_at > statement_timestamp())))
			""", nativeQuery = true)
	boolean canAppeal(long sanctionId, long userId);

	@Modifying
	@Query(value = """
			INSERT INTO sanction_appeal_identity_attempts (id, sanction_id, user_id, expires_at)
			VALUES (:id, :sanctionId, :userId, :expiresAt)
			""", nativeQuery = true)
	void createAttempt(UUID id, long sanctionId, long userId, Instant expiresAt);

	@Query(value = """
			SELECT EXISTS (SELECT 1 FROM sanction_appeal_identity_attempts
				WHERE id = :id AND sanction_id = :sanctionId AND user_id = :userId AND expires_at > statement_timestamp())
			""", nativeQuery = true)
	boolean ownsLiveAttempt(UUID id, long sanctionId, long userId);

	@Modifying
	@Query(value = """
			DELETE FROM sanction_appeal_identity_attempts
			WHERE id = :id AND sanction_id = :sanctionId AND user_id = :userId AND expires_at > statement_timestamp()
			""", nativeQuery = true)
	int consumeAttempt(UUID id, long sanctionId, long userId);

	@Modifying
	@Query(value = """
			DELETE FROM sanction_appeal_identity_attempts WHERE id IN (
				SELECT id FROM sanction_appeal_identity_attempts WHERE expires_at <= statement_timestamp()
				ORDER BY expires_at, id LIMIT 500 FOR UPDATE SKIP LOCKED)
			""", nativeQuery = true)
	void deleteExpiredAttempts();

	@Modifying
	@Query(value = """
			INSERT INTO appeal_attachments (appeal_id, data, created_at, expires_at)
			SELECT id, :data, created_at, created_at + INTERVAL '2160 hours' FROM sanction_appeals WHERE id = :appealId
			""", nativeQuery = true)
	void attachPhoto(long appealId, byte[] data);

	@Query(value = """
			SELECT data FROM appeal_attachments WHERE appeal_id = :appealId AND expires_at > statement_timestamp()
			""", nativeQuery = true)
	Optional<byte[]> readPhoto(long appealId);

	@Modifying
	@Query(value = """
			UPDATE appeal_attachments SET expires_at = :until, retention_reason = :reason
			WHERE appeal_id = :appealId AND expires_at > statement_timestamp() AND expires_at < :until
			""", nativeQuery = true)
	int extendPhoto(long appealId, Instant until, String reason);

	@Modifying
	@Query(value = """
			DELETE FROM appeal_attachments WHERE id IN (
				SELECT id FROM appeal_attachments WHERE expires_at <= statement_timestamp()
				ORDER BY expires_at, id LIMIT 500 FOR UPDATE SKIP LOCKED)
			""", nativeQuery = true)
	void deleteExpiredPhotos();

	@Query(value = """
			INSERT INTO sanction_appeals (sanction_id, user_id, reason, status, due_at, created_at)
			VALUES (:sanctionId, :userId, :reason, 'RECEIVED', statement_timestamp() + INTERVAL '168 hours',
				statement_timestamp())
			ON CONFLICT (sanction_id) DO NOTHING RETURNING id
			""", nativeQuery = true)
	Optional<Long> submitAppeal(long sanctionId, long userId, String reason);

	@Query(value = APPEAL_FIELDS + " WHERE a.sanction_id = :sanctionId AND a.user_id = :userId", nativeQuery = true)
	Optional<AppealRow> findOwnAppeal(long sanctionId, long userId);

	@Query(value = APPEAL_FIELDS + " WHERE a.id < :beforeId ORDER BY a.id DESC LIMIT 21", nativeQuery = true)
	List<AppealRow> listAppeals(long beforeId);

	@Query(value = APPEAL_FIELDS + " WHERE a.id = :appealId", nativeQuery = true)
	Optional<AppealRow> findAdminAppeal(long appealId);

	@Query(value = APPEAL_FIELDS + " WHERE a.id = :appealId FOR UPDATE OF a", nativeQuery = true)
	Optional<AppealRow> lockAppeal(long appealId);

	@Modifying
	@Query(value = """
			UPDATE sanction_appeals SET reviewer_admin_id = :adminId, status = 'REVIEWING',
				due_at = due_at + :hours * INTERVAL '1 hour', extension_reason = :reason,
				extended_at = statement_timestamp()
			WHERE id = :id AND extended_at IS NULL AND status <> 'COMPLETED'
			""", nativeQuery = true)
	int extend(long id, long adminId, int hours, String reason);

	@Modifying
	@Query(value = """
			UPDATE sanction_appeals SET reviewer_admin_id = :adminId, status = 'COMPLETED', result = :result,
				decision_reason = :reason, resolved_at = statement_timestamp()
			WHERE id = :id
			""", nativeQuery = true)
	void complete(long id, long adminId, String result, String reason);

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, created_at)
			VALUES (:admin, :action, 'SANCTION_APPEAL', :id, statement_timestamp())
			""", nativeQuery = true)
	void audit(long admin, String action, long id);

	interface AppealRow {
		long getId();
		long getSanctionId();
		long getUserId();
		String getReason();
		String getStatus();
		Instant getDueAt();
		Long getReviewerId();
		long getOriginalAdminId();
		String getSanctionType();
		String getSanctionReason();
		String getSanctionStatus();
		Instant getSanctionStartsAt();
		Instant getSanctionEndsAt();
		Long getReportId();
		boolean getExtended();
		String getResult();
		String getDecisionReason();
		Instant getCreatedAt();
		boolean getHasAttachment();
	}
}
