package com.domeet.backend.domain.admin.repository;

import com.domeet.backend.domain.admin.entity.UserSanction;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserSanctionRepository extends JpaRepository<UserSanction, Long> {
	@Query(value = """
			SELECT EXISTS (SELECT 1 FROM user_sanctions WHERE user_id = :userId
				AND status = 'ACTIVE' AND starts_at <= :now AND ends_at > :now)
			""", nativeQuery = true)
	boolean hasActiveRestriction(long userId, Instant now);

	@Query(value = """
			SELECT * FROM user_sanctions WHERE user_id = :userId
				AND status = 'ACTIVE' AND starts_at <= :now AND ends_at > :now
			""", nativeQuery = true)
	Optional<UserSanction> findActiveRestriction(long userId, Instant now);

	@Modifying
	@Query(value = """
			UPDATE user_sanctions SET status = 'EXPIRED', released_at = ends_at
			WHERE user_id = :userId AND status = 'ACTIVE' AND ends_at <= :now
			""", nativeQuery = true)
	void expireForUser(long userId, Instant now);

	@Modifying
	@Query(value = """
			UPDATE user_sanctions SET status = 'EXPIRED', released_at = ends_at
			WHERE id IN (SELECT id FROM user_sanctions WHERE status = 'ACTIVE' AND ends_at <= :now
				ORDER BY ends_at, id LIMIT 500 FOR UPDATE SKIP LOCKED)
			""", nativeQuery = true)
	void expireBatch(Instant now);

	@Query(value = """
			INSERT INTO user_sanctions (user_id, admin_id, type, status, reason, starts_at, ends_at, created_at)
			VALUES (:userId, :adminId, 'TEMP_RESTRICTION', 'ACTIVE', :reason, :startsAt, :endsAt, :startsAt)
			ON CONFLICT (user_id) WHERE status = 'ACTIVE' DO NOTHING
			RETURNING id
			""", nativeQuery = true)
	Optional<Long> startRestriction(long userId, long adminId, String reason, Instant startsAt, Instant endsAt);

	@Modifying
	@Query(value = """
			UPDATE user_sanctions SET status = 'RELEASED', released_at = :now, released_by = :adminId,
				release_reason = :reason
			WHERE id = :id AND user_id = :userId AND status = 'ACTIVE' AND ends_at > :now
			""", nativeQuery = true)
	int releaseRestriction(long userId, long id, long adminId, String reason, Instant now);

	@Modifying
	@Query(value = """
			INSERT INTO admin_audit_logs (admin_id, action, target_type, target_id, created_at)
			VALUES (:adminId, :action, 'USER_SANCTION', :id, :now)
			""", nativeQuery = true)
	void audit(long adminId, String action, long id, Instant now);
}
