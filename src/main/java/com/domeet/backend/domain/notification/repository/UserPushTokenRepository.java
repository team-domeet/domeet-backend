package com.domeet.backend.domain.notification.repository;

import com.domeet.backend.domain.notification.entity.UserPushToken;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserPushTokenRepository extends JpaRepository<UserPushToken, Long> {
	@Modifying
	@Query("update UserPushToken t set t.active = false where t.sessionId = :sessionId and t.active and t.pushToken <> :token")
	void deactivateOtherTokens(UUID sessionId, String token);

	@Modifying
	@Query("update UserPushToken t set t.active = false where t.sessionId = :sessionId and t.active")
	void deactivateSession(UUID sessionId);

	@Modifying
	@Query("update UserPushToken t set t.active = false where t.userId = :userId and t.active")
	void deactivateUser(long userId);

	@Modifying
	@Query("update UserPushToken t set t.active = false where t.id = :id and t.lastRegisteredAt = :registeredAt")
	void deactivateUnregistered(long id, Instant registeredAt);

	// The provider token has one owner even if the same device changes accounts.
	@Modifying
	@Query(value = """
			INSERT INTO user_push_tokens (user_id, session_id, push_token, platform, is_active, last_registered_at, created_at)
			VALUES (:userId, :sessionId, :token, :platform, true, :now, :now)
			ON CONFLICT (push_token) DO UPDATE SET user_id = excluded.user_id, session_id = excluded.session_id,
			    platform = excluded.platform, is_active = true, last_registered_at = excluded.last_registered_at
			""", nativeQuery = true)
	void register(long userId, UUID sessionId, String token, String platform, Instant now);
}
