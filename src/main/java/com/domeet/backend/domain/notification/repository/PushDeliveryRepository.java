package com.domeet.backend.domain.notification.repository;

import com.domeet.backend.domain.notification.entity.PushDelivery;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PushDeliveryRepository extends JpaRepository<PushDelivery, Long> {
	@Modifying(flushAutomatically = true)
	@Query(value = """
			INSERT INTO notification_push_deliveries (notification_id, push_token_id, available_at)
			SELECT :notificationId, token.id, :now
			FROM user_push_tokens token
			JOIN user_sessions session ON session.id = token.session_id AND session.user_id = token.user_id
			WHERE token.user_id = :userId AND token.platform = 'ANDROID' AND token.is_active
			  AND session.revoked_at IS NULL AND session.expires_at > :now
			ON CONFLICT (notification_id, push_token_id) DO NOTHING
			""", nativeQuery = true)
	void enqueue(long notificationId, long userId, Instant now);

	// Claim and commit before contacting FCM. An expired lease can be reclaimed by another worker.
	@Query(value = """
			WITH candidate AS (
				SELECT id FROM notification_push_deliveries WHERE available_at <= :now
				ORDER BY available_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
			)
			UPDATE notification_push_deliveries delivery
			SET available_at = :leaseUntil, lease_id = :leaseId, attempt_count = attempt_count + 1
			FROM candidate WHERE delivery.id = candidate.id
			RETURNING delivery.id, delivery.attempt_count AS "attemptCount"
			""", nativeQuery = true)
	Optional<Claim> claim(Instant now, Instant leaseUntil, UUID leaseId);

	@Query(value = """
			SELECT n.id AS "notificationId", n.title, n.body, t.push_token AS "token",
			       t.id AS "tokenId", t.last_registered_at AS "registeredAt", lifetime.deadline,
			       CAST(FLOOR(EXTRACT(EPOCH FROM lifetime.deadline - CAST(:now AS timestamptz))) AS bigint)
			           AS "remainingSeconds"
			FROM notification_push_deliveries d
			JOIN notifications n ON n.id = d.notification_id
			JOIN notification_events event ON event.id = n.event_id AND event.reference_type = 'CHAT_PARTICIPATION'
			JOIN user_push_tokens t ON t.id = d.push_token_id AND t.user_id = n.user_id
			JOIN user_sessions s ON s.id = t.session_id AND s.user_id = t.user_id
			JOIN users u ON u.id = n.user_id
			JOIN group_chat_rooms room ON room.id = n.target_id AND n.target_type = 'CHAT_ROOM'
			JOIN match_requests request ON request.id = room.match_request_id
			CROSS JOIN LATERAL (
			    SELECT LEAST(n.created_at + interval '15 minutes', n.expires_at) AS deadline
			) lifetime
			WHERE d.id = :id AND d.lease_id = :leaseId AND d.available_at > :now AND n.type = 'CHAT_REINVITED'
			  AND lifetime.deadline > :now
			  AND t.is_active AND t.platform = 'ANDROID' AND s.revoked_at IS NULL AND s.expires_at > :now
			  AND u.status = 'ACTIVE' AND room.closed_at IS NULL AND request.status = 'MATCHED'
			  AND EXISTS (SELECT 1 FROM group_chat_members m WHERE m.id = event.reference_id
			              AND m.chat_room_id = room.id AND m.user_id = u.id AND m.left_at IS NULL)
			  AND NOT EXISTS (SELECT 1 FROM user_sanctions restriction
			                  WHERE restriction.user_id = u.id AND restriction.status = 'ACTIVE'
			                    AND restriction.starts_at <= :now
			                    AND (restriction.ends_at IS NULL OR restriction.ends_at > :now))
			""", nativeQuery = true)
	Optional<Payload> findDeliverable(long id, UUID leaseId, Instant now);

	@Modifying
	@Query(value = """
			DELETE FROM notification_push_deliveries
			WHERE id = :id AND lease_id = :leaseId AND available_at > :now
			""", nativeQuery = true)
	int complete(long id, UUID leaseId, Instant now);

	@Modifying
	@Query(value = """
			UPDATE notification_push_deliveries SET available_at = :availableAt, lease_id = NULL
			WHERE id = :id AND lease_id = :leaseId AND available_at > :now
			""", nativeQuery = true)
	void retry(long id, UUID leaseId, Instant now, Instant availableAt);

	interface Claim {
		long getId();
		int getAttemptCount();
	}

	interface Payload {
		long getNotificationId();
		String getTitle();
		String getBody();
		String getToken();
		long getTokenId();
		Instant getRegisteredAt();
		Instant getDeadline();
		long getRemainingSeconds();
	}
}
