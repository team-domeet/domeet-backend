package com.domeet.backend.domain.admin.repository;

import com.domeet.backend.domain.admin.entity.UserSanction;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserSanctionRepository extends JpaRepository<UserSanction, Long> {
	@Query(value = """
			SELECT type FROM user_sanctions WHERE user_id = :userId
				AND status = 'ACTIVE' AND starts_at <= :now AND (type = 'PERMANENT' OR ends_at > :now)
			""", nativeQuery = true)
	Optional<String> findActiveRestrictionType(long userId, Instant now);

	@Query(value = """
			SELECT * FROM user_sanctions WHERE user_id = :userId
				AND status = 'ACTIVE' AND starts_at <= :now AND (type = 'PERMANENT' OR ends_at > :now)
			""", nativeQuery = true)
	Optional<UserSanction> findActiveRestriction(long userId, Instant now);

	@Query(value = "SELECT * FROM user_sanctions WHERE user_id = :userId AND status = 'ACTIVE'", nativeQuery = true)
	Optional<UserSanction> findUnreleasedRestriction(long userId);

	@Query(value = """
			SELECT id, type, reason, CASE WHEN status = 'ACTIVE' AND ends_at <= :now THEN 'EXPIRED' ELSE status END AS status,
			    starts_at AS "startsAt", ends_at AS "endsAt", report_id AS "reportId"
			FROM user_sanctions WHERE user_id = :userId ORDER BY id DESC LIMIT 20
			""", nativeQuery = true)
	List<HistoryRow> findRecentHistory(long userId, Instant now);

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, created_at)
			VALUES (:adminId, 'VIEW_USER_SANCTIONS', 'USER', :userId, :now)
			""", nativeQuery = true)
	void auditHistoryRead(long adminId, long userId, Instant now);

	interface HistoryRow {
		long getId();
		String getType();
		String getReason();
		String getStatus();
		Instant getStartsAt();
		Instant getEndsAt();
		Long getReportId();
	}

	@Modifying
	@Query(value = """
			UPDATE user_sanctions SET status = 'EXPIRED', released_at = ends_at
			WHERE user_id = :userId AND status = 'ACTIVE' AND ends_at <= :now
			""", nativeQuery = true)
	int expireForUser(long userId, Instant now);

	@Query(value = """
			SELECT user_id FROM user_sanctions WHERE status = 'ACTIVE' AND ends_at <= statement_timestamp()
			ORDER BY ends_at, id LIMIT 500
			""", nativeQuery = true)
	List<Long> findDueUserIds();

	@Query(value = """
			INSERT INTO user_sanctions (user_id, admin_id, type, status, reason, starts_at, ends_at, created_at)
			VALUES (:userId, :adminId, 'TEMP_RESTRICTION', 'ACTIVE', :reason, :startsAt, :endsAt, :startsAt)
			ON CONFLICT (user_id) WHERE status = 'ACTIVE' DO NOTHING
			RETURNING id
			""", nativeQuery = true)
	Optional<Long> startRestriction(long userId, long adminId, String reason, Instant startsAt, Instant endsAt);

	@Query(value = """
			INSERT INTO user_sanctions (user_id, admin_id, report_id, type, status, reason,
				starts_at, ends_at, created_at, notified_at)
			VALUES (:userId, :adminId, :reportId, :type, CASE WHEN :type = 'WARNING' THEN 'ISSUED' ELSE 'ACTIVE' END,
				:reason, :startsAt, :endsAt, :now, :now)
			RETURNING id
			""", nativeQuery = true)
	long issueFormalSanction(long userId, long adminId, Long reportId, String type, String reason, Instant startsAt,
			Instant endsAt, Instant now);

	@Modifying
	@Query(value = """
			UPDATE user_sanctions SET status = 'RELEASED', released_at = :now, released_by = :adminId,
				release_reason = :reason
			WHERE id = :id AND user_id = :userId AND status = 'ACTIVE' AND ends_at > :now
				AND (type = 'TEMP_RESTRICTION') = :temporary
			""", nativeQuery = true)
	int releaseRestriction(long userId, long id, long adminId, String reason, Instant now, boolean temporary);

	@Modifying
	@Query(value = """
			UPDATE user_sanctions SET status = 'RELEASED', released_at = :now, released_by = :adminId,
				release_reason = :reason
			WHERE id = :id AND user_id = :userId AND
				((type = 'WARNING' AND status = 'ISSUED') OR
				 (type = 'PERMANENT' AND status = 'ACTIVE') OR
				 (type IN ('SUSPEND_7D','SUSPEND_30D') AND status = 'ACTIVE' AND ends_at > :now))
			""", nativeQuery = true)
	void releaseOnAppeal(long userId, long id, long adminId, String reason, Instant now);

	@Modifying
	@Query(value = """
			UPDATE user_sanctions SET type = 'SUSPEND_7D', ends_at = starts_at + INTERVAL '168 hours',
				status = CASE WHEN starts_at + INTERVAL '168 hours' <= :now THEN 'RELEASED' ELSE status END,
				released_at = CASE WHEN starts_at + INTERVAL '168 hours' <= :now THEN CAST(:now AS timestamptz) END,
				released_by = CASE WHEN starts_at + INTERVAL '168 hours' <= :now THEN CAST(:adminId AS bigint) END,
				release_reason = CASE WHEN starts_at + INTERVAL '168 hours' <= :now THEN :reason END
			WHERE id = :id AND user_id = :userId AND type = 'SUSPEND_30D' AND status = 'ACTIVE' AND ends_at > :now
			""", nativeQuery = true)
	void reduceOnAppeal(long userId, long id, long adminId, String reason, Instant now);

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, created_at)
			VALUES (:adminId, :action, 'USER_SANCTION', :id, :now)
			""", nativeQuery = true)
	void audit(long adminId, String action, long id, Instant now);
}
