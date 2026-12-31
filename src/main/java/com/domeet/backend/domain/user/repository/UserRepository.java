package com.domeet.backend.domain.user.repository;

import com.domeet.backend.domain.user.entity.User;
import com.domeet.backend.domain.user.enums.UserStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :id")
	Optional<User> lockById(long id);

	@Query(value = "SELECT id FROM users WHERE id = :id AND status = 'ACTIVE' FOR UPDATE NOWAIT", nativeQuery = true)
	Optional<Long> lockActiveSuccessionCandidate(long id);

	boolean existsByIdAndVerifiedAt(long id, Instant verifiedAt);
	Optional<User> findByVerifiedIdentityKeyAndIdNot(String key, long id);
	Optional<User> findByVerifiedIdentityKeyAndStatus(String key, UserStatus status);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<User> findByIdAndVerifiedIdentityKeyAndStatus(long id, String key, UserStatus status);

	@Modifying
	@Query(value = """
			UPDATE users u SET verified_identity_key = NULL, birth_year = NULL,
			  verified_at = NULL, updated_at = statement_timestamp()
			WHERE u.status = 'PENDING' AND u.verified_identity_key = :key
			  AND EXISTS (SELECT 1 FROM signup_progress p WHERE p.user_id = u.id
			              AND p.expires_at <= statement_timestamp())
			""", nativeQuery = true)
	int releaseExpiredSignupIdentity(String key);

	@Query(value = """
			SELECT * FROM users WHERE status = 'WITHDRAWN' AND profile_photo_cleanup_pending
			ORDER BY updated_at, id LIMIT 20 FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	List<User> lockPendingWithdrawalPhotoCleanup();

	@Modifying
	@Query(value = "UPDATE users SET updated_at = statement_timestamp() WHERE id = :userId", nativeQuery = true)
	void deferWithdrawalPhotoCleanup(long userId);

	@Modifying(flushAutomatically = true)
	@Query(value = """
			WITH sessions AS (DELETE FROM user_sessions WHERE user_id = :userId),
			     social AS (DELETE FROM social_accounts WHERE user_id = :userId),
			     signup AS (DELETE FROM signup_progress WHERE user_id = :userId),
			     appeal_attempts AS (DELETE FROM sanction_appeal_identity_attempts WHERE user_id = :userId),
			     profiles AS (DELETE FROM user_profiles WHERE user_id = :userId),
			     interests AS (DELETE FROM user_interests WHERE user_id = :userId),
			     recent AS (DELETE FROM recent_group_views WHERE user_id = :userId),
			     favorites AS (DELETE FROM favorite_groups WHERE user_id = :userId),
			     filters AS (DELETE FROM user_discover_filters WHERE user_id = :userId),
			     contexts AS (DELETE FROM user_group_contexts WHERE user_id = :userId),
			     notification_settings AS (DELETE FROM chat_notification_settings WHERE user_id = :userId),
			     votes AS (DELETE FROM match_votes WHERE user_id = :userId),
			     operators AS (UPDATE admin_accounts SET is_active = false, updated_at = statement_timestamp()
			                   WHERE user_id = :userId AND is_active)
			DELETE FROM notifications WHERE user_id = :userId
			""", nativeQuery = true)
	void deleteWithdrawalPersonalData(long userId);

}
