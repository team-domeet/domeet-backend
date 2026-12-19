package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.ChatViewPresence;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface ChatViewPresenceRepository extends Repository<ChatViewPresence, UUID> {
	@Modifying
	@Query(value = """
			INSERT INTO chat_view_presence (session_id, participant_id, view_id, expires_at)
			VALUES (:sessionId, :participantId, :viewId, :expiresAt)
			ON CONFLICT (session_id) DO UPDATE SET participant_id = EXCLUDED.participant_id,
			    view_id = EXCLUDED.view_id, expires_at = EXCLUDED.expires_at
			""", nativeQuery = true)
	void refresh(UUID sessionId, long participantId, UUID viewId, Instant expiresAt);

	@Modifying
	@Query(value = """
			DELETE FROM chat_view_presence WHERE session_id = :sessionId AND view_id = :viewId
			""", nativeQuery = true)
	void clear(UUID sessionId, UUID viewId);

	@Query(value = """
			SELECT DISTINCT p.user_id FROM chat_view_presence presence
			JOIN group_chat_members p ON p.id = presence.participant_id
			JOIN group_chat_rooms room ON room.id = p.chat_room_id
			JOIN user_sessions s ON s.id = presence.session_id AND s.user_id = p.user_id
			WHERE p.chat_room_id = :roomId AND p.left_at IS NULL AND presence.expires_at > :now
			  AND room.closed_at IS NULL AND s.revoked_at IS NULL AND s.expires_at > :now
			""", nativeQuery = true)
	List<Long> findViewingUserIds(long roomId, Instant now);
}
