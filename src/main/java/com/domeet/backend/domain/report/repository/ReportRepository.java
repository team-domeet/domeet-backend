package com.domeet.backend.domain.report.repository;

import com.domeet.backend.domain.report.entity.Report;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReportRepository extends JpaRepository<Report, Long> {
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
			VALUES (:userId,'MESSAGE',:messageId,:reason,:description,'RECEIVED',:at,CAST(:at AS timestamptz) + interval '365 days')
			ON CONFLICT (reporter_user_id,target_type,target_id,reason)
				WHERE status IN ('RECEIVED','REVIEWING') DO NOTHING
			RETURNING id
			""", nativeQuery = true)
	Optional<Long> insertMessageReport(long userId, long messageId, String reason, String description, Instant at);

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
