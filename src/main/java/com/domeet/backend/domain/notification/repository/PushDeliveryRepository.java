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
			JOIN users u ON u.id = token.user_id AND u.push_enabled
			JOIN notifications n ON n.id = :notificationId AND n.user_id = token.user_id
			WHERE token.user_id = :userId AND token.platform = 'ANDROID' AND token.is_active
			  AND session.revoked_at IS NULL AND session.expires_at > :now
			  AND NOT EXISTS (SELECT 1 FROM chat_notification_settings setting WHERE setting.user_id = token.user_id
			      AND setting.chat_room_id = n.target_id AND n.target_type = 'CHAT_ROOM' AND setting.push_muted
			      AND n.type IN ('CHAT_NEW_MESSAGE', 'CHAT_REINVITED'))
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
			JOIN notification_events event ON event.id = n.event_id
			JOIN user_push_tokens t ON t.id = d.push_token_id AND t.user_id = n.user_id
			JOIN user_sessions s ON s.id = t.session_id AND s.user_id = t.user_id
			JOIN users u ON u.id = n.user_id
			LEFT JOIN group_chat_rooms room ON room.id = n.target_id AND n.target_type = 'CHAT_ROOM'
			LEFT JOIN match_requests request ON request.id = CASE
			    WHEN event.reference_type = 'MATCH_REQUEST' THEN event.reference_id
			    WHEN event.reference_type IN ('CHAT_PARTICIPATION', 'CHAT_MESSAGE') THEN room.match_request_id END
			CROSS JOIN LATERAL (
			    SELECT LEAST(n.created_at + interval '15 minutes', n.expires_at,
			        CASE WHEN n.type IN ('MATCH_VOTING_STARTED', 'MATCH_VOTING_REMINDER', 'MATCH_GROUP_UPDATED')
			             THEN request.expires_at END) AS deadline
			) lifetime
			WHERE d.id = :id AND d.lease_id = :leaseId AND d.available_at > :now
			  AND lifetime.deadline > :now
			  AND t.is_active AND t.platform = 'ANDROID' AND s.revoked_at IS NULL AND s.expires_at > :now
			  AND u.status = 'ACTIVE' AND u.push_enabled
			  AND NOT EXISTS (SELECT 1 FROM chat_notification_settings setting WHERE setting.user_id = u.id
			      AND setting.chat_room_id = n.target_id AND n.target_type = 'CHAT_ROOM' AND setting.push_muted
			      AND n.type IN ('CHAT_NEW_MESSAGE', 'CHAT_REINVITED'))
			  AND (
			    (n.type IN ('CHAT_REINVITED', 'MATCH_SUCCEEDED') AND room.closed_at IS NULL
			      AND room.match_request_id = request.id AND request.status = 'MATCHED'
			      AND EXISTS (SELECT 1 FROM group_members member JOIN groups g ON g.id = member.group_id
			          WHERE member.user_id = u.id AND member.left_at IS NULL AND g.status = 'ACTIVE'
			            AND g.id IN (request.requester_group_id, request.target_group_id))
			      AND EXISTS (SELECT 1 FROM group_chat_members m
			          WHERE m.chat_room_id = room.id AND m.user_id = u.id AND m.left_at IS NULL
			            AND (n.type = 'MATCH_SUCCEEDED' OR m.id = event.reference_id)))
			    OR (n.type = 'CHAT_NEW_MESSAGE' AND event.reference_type = 'CHAT_MESSAGE' AND room.closed_at IS NULL
			      AND EXISTS (SELECT 1 FROM chat_messages message JOIN group_chat_members m ON m.chat_room_id = message.chat_room_id
			          WHERE message.id = event.reference_id AND message.chat_room_id = room.id AND NOT message.is_deleted
			            AND m.user_id = u.id AND m.left_at IS NULL AND m.joined_at <= message.created_at
			            AND NOT EXISTS (SELECT 1 FROM chat_view_presence presence JOIN user_sessions viewer ON viewer.id = presence.session_id
			                WHERE presence.participant_id = m.id AND presence.expires_at > :now
			                  AND viewer.user_id = u.id AND viewer.revoked_at IS NULL AND viewer.expires_at > :now))
			      AND EXISTS (SELECT 1 FROM group_members member JOIN groups g ON g.id = member.group_id
			          WHERE member.user_id = u.id AND member.left_at IS NULL AND g.status = 'ACTIVE'
			            AND ((room.room_type = 'GROUP' AND g.id = room.group_id)
			              OR (room.room_type = 'OFFICIAL' AND request.status = 'MATCHED'
			                AND g.id IN (request.requester_group_id, request.target_group_id)))))
			    OR (n.type = 'MATCH_VOTING_STARTED' AND request.status = 'VOTING'
			      AND EXISTS (SELECT 1 FROM group_members member JOIN groups g ON g.id = member.group_id
			          WHERE member.user_id = u.id AND member.left_at IS NULL AND g.status = 'ACTIVE'
			            AND g.id IN (request.requester_group_id, request.target_group_id)))
			    OR ((n.type IN ('MATCH_VOTING_REMINDER', 'MATCH_GROUP_UPDATED') AND request.status = 'VOTING'
			          OR n.type = 'MATCH_FAILED' AND request.status = 'FAILED' AND request.failure_reason = 'INSUFFICIENT_VOTERS'
			          OR n.type = 'MATCH_EXPIRED' AND request.status = 'FAILED' AND request.failure_reason = 'EXPIRED')
			      AND EXISTS (SELECT 1 FROM match_vote_eligibilities e
			          JOIN match_vote_groups vg ON vg.id = e.match_vote_group_id
			          JOIN group_members member ON member.id = e.group_member_id
			          JOIN groups g ON g.id = member.group_id
			          WHERE vg.match_request_id = request.id AND e.user_id = u.id AND e.is_eligible
			            AND member.left_at IS NULL AND g.status = 'ACTIVE'
			            AND NOT EXISTS (SELECT 1 FROM group_members other WHERE other.user_id = u.id
			                AND other.left_at IS NULL AND other.group_id <> member.group_id
			                AND other.group_id IN (request.requester_group_id, request.target_group_id))
			            AND (n.type <> 'MATCH_VOTING_REMINDER' OR NOT EXISTS (
			                SELECT 1 FROM match_votes v WHERE v.match_vote_group_id = vg.id AND v.user_id = u.id))))
			  )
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
