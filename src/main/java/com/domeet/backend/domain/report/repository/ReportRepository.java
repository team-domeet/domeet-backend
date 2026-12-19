package com.domeet.backend.domain.report.repository;

import com.domeet.backend.domain.report.entity.Report;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReportRepository extends JpaRepository<Report, Long> {
	@Query(value = """
			SELECT status FROM reports WHERE id = :reportId AND reporter_user_id = :userId
				AND expires_at > statement_timestamp()
			""", nativeQuery = true)
	Optional<String> findReporterStatus(long reportId, long userId);

	@Query(value = """
			SELECT status FROM reports r WHERE id = :reportId AND (expires_at > statement_timestamp() OR EXISTS (
				SELECT 1 FROM report_evidence e WHERE e.report_id = r.id AND e.expires_at > statement_timestamp()
			)) FOR UPDATE OF r
			""", nativeQuery = true)
	Optional<String> lockAvailableReport(long reportId);

	@Query(value = """
			SELECT CASE r.target_type
				WHEN 'USER' THEN r.target_id
				WHEN 'MESSAGE' THEN (
					SELECT CAST(e.snapshot_data->>'senderUserId' AS bigint) FROM report_evidence e
					WHERE e.report_id = r.id AND e.evidence_type = 'CHAT_MESSAGE'
						AND e.snapshot_data->>'target' = 'true' AND e.expires_at > statement_timestamp()
					ORDER BY e.sequence_no LIMIT 1
				)
			END AS user_id
			FROM reports r WHERE r.id = :reportId
			""", nativeQuery = true)
	Optional<Long> findSanctionUserId(long reportId);

	@Modifying
	@Query(value = """
			UPDATE reports SET status = 'COMPLETED', resolution = :resolution, resolved_at = statement_timestamp()
			WHERE id = :reportId
			""", nativeQuery = true)
	void completeWithSanction(long reportId, String resolution);

	@Modifying
	@Query(value = "UPDATE reports SET status = 'REVIEWING', assigned_admin_id = :adminId WHERE id = :reportId",
			nativeQuery = true)
	void startReview(long reportId, long adminId);

	@Modifying
	@Query(value = """
			UPDATE reports SET status = 'COMPLETED', resolution = 'NO_ACTION', resolved_at = statement_timestamp()
			WHERE id = :reportId
			""", nativeQuery = true)
	void completeWithoutAction(long reportId);

	@Modifying
	@Query(value = """
			UPDATE report_evidence SET expires_at = :expiresAt, retention_reason = :reason
			WHERE report_id = :reportId AND expires_at > statement_timestamp() AND expires_at < :expiresAt
			""", nativeQuery = true)
	int extendEvidence(long reportId, Instant expiresAt, String reason);

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, created_at)
			VALUES (:adminId, :action, 'REPORT', :reportId, statement_timestamp())
			""", nativeQuery = true)
	void auditReviewAction(long adminId, String action, long reportId);

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, details, created_at)
			VALUES (:adminId, 'EXTEND_EVIDENCE_RETENTION', 'REPORT', :reportId,
				jsonb_build_object('expiresAt', CAST(:expiresAt AS timestamptz), 'evidenceCount', CAST(:count AS integer),
					'reason', CAST(:reason AS text)),
				statement_timestamp())
			""", nativeQuery = true)
	void auditRetentionExtension(long adminId, long reportId, Instant expiresAt, int count, String reason);

	// Serialize access with changes to the operator account until the audit is committed.
	@Query(value = "SELECT id FROM admin_accounts WHERE user_id = :userId AND is_active FOR SHARE", nativeQuery = true)
	Optional<Long> lockActiveAdmin(long userId);

	@Query(value = "SELECT id, role FROM admin_accounts WHERE user_id = :userId AND is_active FOR SHARE", nativeQuery = true)
	Optional<OperatorAccount> lockOperatorAccount(long userId);

	interface OperatorAccount {
		long getId();
		String getRole();
	}

	@Query(value = """
			SELECT id, target_type AS "targetType", target_id AS "targetId", reason, status,
				created_at AS "createdAt", expires_at AS "expiresAt"
			FROM reports r WHERE id < :beforeId AND (expires_at > statement_timestamp() OR EXISTS (
				SELECT 1 FROM report_evidence e WHERE e.report_id = r.id AND e.expires_at > statement_timestamp()
			))
			ORDER BY id DESC LIMIT :size
			""", nativeQuery = true)
	List<ReportSummary> listAdminReports(long beforeId, int size);

	@Query(value = """
			SELECT id, target_type AS "targetType", target_id AS "targetId", reason, status,
				created_at AS "createdAt", expires_at AS "expiresAt", description,
				assigned_admin_id AS "assignedAdminId", resolution, resolved_at AS "resolvedAt"
			FROM reports r WHERE id = :reportId AND (expires_at > statement_timestamp() OR EXISTS (
				SELECT 1 FROM report_evidence e WHERE e.report_id = r.id AND e.expires_at > statement_timestamp()
			))
			""", nativeQuery = true)
	Optional<ReportDetail> findAdminReport(long reportId);

	@Query(value = """
			SELECT e.id, e.sequence_no AS "sequence", CAST(e.snapshot_data->>'messageId' AS bigint) AS "messageId",
				CAST(e.snapshot_data->>'senderUserId' AS bigint) AS "senderUserId",
				e.snapshot_data->>'content' AS content,
				CAST(e.snapshot_data->>'createdAt' AS timestamptz) AS "sentAt",
				CAST(e.snapshot_data->>'deleted' AS boolean) AS deleted,
				CAST(e.snapshot_data->>'target' AS boolean) AS "reportedMessage",
				(SELECT CAST(count(*) AS integer) FROM report_evidence_images i WHERE i.evidence_id = e.id) AS "imageCount",
				e.expires_at AS "expiresAt"
			FROM report_evidence e
			WHERE e.report_id = :reportId AND e.evidence_type = 'CHAT_MESSAGE' AND e.expires_at > statement_timestamp()
			ORDER BY e.sequence_no
			""", nativeQuery = true)
	List<MessageEvidence> findMessageEvidence(long reportId);

	@Query(value = """
			SELECT i.data FROM report_evidence_images i JOIN report_evidence e ON e.id = i.evidence_id
			JOIN reports r ON r.id = e.report_id
			WHERE r.id = :reportId AND e.id = :evidenceId AND i.display_order = :position
				AND e.expires_at > statement_timestamp()
			""", nativeQuery = true)
	Optional<byte[]> findEvidenceImage(long reportId, long evidenceId, short position);

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, details, created_at)
			VALUES (:adminId, :action, 'REPORT', :reportId,
				jsonb_strip_nulls(jsonb_build_object('evidenceId', CAST(:evidenceId AS bigint),
					'position', CAST(:position AS smallint))), statement_timestamp())
			""", nativeQuery = true)
	void auditReportRead(long adminId, String action, long reportId, Long evidenceId, Short position);

	interface ReportSummary {
		long getId();
		String getTargetType();
		long getTargetId();
		String getReason();
		String getStatus();
		Instant getCreatedAt();
		Instant getExpiresAt();
	}

	interface ReportDetail extends ReportSummary {
		String getDescription();
		Long getAssignedAdminId();
		String getResolution();
		Instant getResolvedAt();
	}

	interface MessageEvidence {
		long getId();
		short getSequence();
		long getMessageId();
		Long getSenderUserId();
		String getContent();
		Instant getSentAt();
		boolean getDeleted();
		boolean getReportedMessage();
		int getImageCount();
		Instant getExpiresAt();
	}

	@Query(value = """
			SELECT CAST(jsonb_build_object('nickname', p.nickname, 'bio', p.bio, 'interests', COALESCE((
				SELECT jsonb_agg(jsonb_build_object('id', i.id, 'name', i.name) ORDER BY i.display_order, i.id)
				FROM user_interests ui JOIN interests i ON i.id = ui.interest_id WHERE ui.user_id = u.id
			), '[]'::jsonb)) AS text) AS snapshot, p.profile_image_key AS "imageKey"
			FROM users u JOIN user_profiles p ON p.user_id = u.id
			WHERE u.id = :id AND u.status = 'ACTIVE'
			""", nativeQuery = true)
	Optional<ProfileSnapshot> findUserSnapshot(long id);

	@Query(value = """
			SELECT CAST(jsonb_build_object('name', g.name, 'description', g.description, 'interests', COALESCE((
				SELECT jsonb_agg(jsonb_build_object('id', i.id, 'name', i.name) ORDER BY i.display_order, i.id)
				FROM group_interests gi JOIN interests i ON i.id = gi.interest_id WHERE gi.group_id = g.id
			), '[]'::jsonb)) AS text) AS snapshot, g.profile_image_key AS "imageKey"
			FROM groups g WHERE g.id = :id AND g.status = 'ACTIVE'
			""", nativeQuery = true)
	Optional<ProfileSnapshot> findGroupSnapshot(long id);

	@Query(value = """
			INSERT INTO report_evidence (report_id,evidence_type,snapshot_data,sequence_no,created_at,expires_at)
			VALUES (:reportId,:type,CAST(:snapshot AS jsonb),1,:at,CAST(:at AS timestamptz) + interval '90 days')
			RETURNING id
			""", nativeQuery = true)
	long insertProfileEvidence(long reportId, String type, String snapshot, Instant at);

	@Modifying
	@Query(value = """
			INSERT INTO report_evidence_images (evidence_id,display_order,data) VALUES (:id,1,:data)
			""", nativeQuery = true)
	void insertProfileEvidencePhoto(long id, byte[] data);

	@Query(value = """
			SELECT e.id, e.evidence_type AS type, CAST(e.snapshot_data AS text) AS snapshot,
				e.expires_at AS "expiresAt",
				EXISTS (SELECT 1 FROM report_evidence_images i WHERE i.evidence_id = e.id) AS "hasPhoto"
			FROM report_evidence e WHERE e.report_id = :reportId AND e.expires_at > statement_timestamp()
				AND e.evidence_type IN ('USER_PROFILE', 'GROUP_PROFILE')
			ORDER BY e.sequence_no
			""", nativeQuery = true)
	List<ProfileEvidence> findProfileEvidence(long reportId);

	interface ProfileSnapshot {
		String getSnapshot();
		String getImageKey();
	}

	interface ProfileEvidence {
		long getId();
		String getType();
		String getSnapshot();
		Instant getExpiresAt();
		boolean getHasPhoto();
	}
	@Modifying
	@Query(value = """
			DELETE FROM report_evidence WHERE id IN (
				SELECT id FROM report_evidence WHERE expires_at <= :now
				ORDER BY expires_at, id LIMIT :batchSize FOR UPDATE SKIP LOCKED
			)
			""", nativeQuery = true)
	int deleteExpiredEvidence(Instant now, int batchSize);

	// Keep the parent record while any evidence is retained, including an active extension.
	@Modifying
	@Query(value = """
			DELETE FROM reports WHERE id IN (
				SELECT r.id FROM reports r WHERE r.expires_at <= :now
					AND NOT EXISTS (SELECT 1 FROM report_evidence e WHERE e.report_id=r.id)
				ORDER BY r.expires_at, r.id LIMIT :batchSize FOR UPDATE OF r SKIP LOCKED
			)
			""", nativeQuery = true)
	int deleteExpiredReportsWithoutEvidence(Instant now, int batchSize);

	@Query(value = """
			INSERT INTO reports (reporter_user_id,target_type,target_id,reason,description,status,created_at,expires_at)
			VALUES (:userId,:targetType,:targetId,:reason,:description,'RECEIVED',:at,CAST(:at AS timestamptz) + interval '365 days')
			ON CONFLICT (reporter_user_id,target_type,target_id,reason)
				WHERE status IN ('RECEIVED','REVIEWING') DO NOTHING
			RETURNING id
			""", nativeQuery = true)
	Optional<Long> insertReport(long userId, String targetType, long targetId, String reason, String description, Instant at);

	@Modifying
	@Query(value = """
			WITH selected AS (
				(SELECT id FROM chat_messages WHERE chat_room_id=:roomId AND created_at >= :joinedAt
					AND (created_at,id) < (:sentAt,:messageId) ORDER BY created_at DESC,id DESC LIMIT 10)
				UNION ALL SELECT :messageId
				UNION ALL
				(SELECT id FROM chat_messages WHERE chat_room_id=:roomId AND created_at >= :joinedAt
					AND (created_at,id) > (:sentAt,:messageId) ORDER BY created_at,id LIMIT 10)
			), copies AS (
				INSERT INTO report_evidence (report_id,evidence_type,snapshot_data,sequence_no,created_at,expires_at)
				SELECT :reportId,'CHAT_MESSAGE',
					jsonb_build_object('messageId',m.id,'roomId',:roomId,'senderUserId',p.user_id,
						'content',m.content,'createdAt',m.created_at,'deleted',m.is_deleted,'target',m.id=:messageId),
					row_number() OVER (ORDER BY m.created_at,m.id), :at, CAST(:at AS timestamptz) + interval '90 days'
				FROM selected s JOIN chat_messages m ON m.id=s.id
				JOIN group_chat_members p ON p.id=m.sender_participant_id
				RETURNING id, snapshot_data
			)
			INSERT INTO report_evidence_images (evidence_id,display_order,data)
			SELECT c.id, i.display_order, i.data FROM copies c
			JOIN chat_message_images i ON i.message_id=CAST(c.snapshot_data->>'messageId' AS bigint)
			""", nativeQuery = true)
	void captureMessageEvidence(long reportId, long roomId, long messageId, Instant joinedAt, Instant sentAt, Instant at);
}
