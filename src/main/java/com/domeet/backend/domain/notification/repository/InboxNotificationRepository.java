package com.domeet.backend.domain.notification.repository;

import com.domeet.backend.domain.notification.entity.InboxNotification;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface InboxNotificationRepository extends JpaRepository<InboxNotification, Long> {
	boolean existsByUserIdAndReadAtIsNullAndExpiresAtAfter(long userId, Instant now);

	// Materialize the locked batch so the delete cannot reevaluate its limit during execution.
	@Modifying(flushAutomatically = true)
	@Query(value = """
			WITH expired AS MATERIALIZED (
				SELECT id FROM notifications WHERE expires_at <= :now
				ORDER BY expires_at, id
				LIMIT :batchSize FOR UPDATE SKIP LOCKED
			)
			DELETE FROM notifications WHERE id IN (SELECT id FROM expired)
			""", nativeQuery = true)
	int deleteExpiredBatch(Instant now, int batchSize);

	// PostgreSQL rechecks the row under the update lock, preserving the first concurrent read.
	@Modifying
	@Query(value = """
			UPDATE notifications
			SET read_at = COALESCE(read_at, statement_timestamp())
			WHERE id = :notificationId AND user_id = :userId AND expires_at > statement_timestamp()
			""", nativeQuery = true)
	int markRead(long notificationId, long userId);

	@Query("""
			select n.id as id, n.type as type, n.title as title, n.body as body, n.createdAt as createdAt, n.readAt as readAt,
				case when exists (
					select viewer.id from GroupChatMember viewer
					join GroupChatRoom room on room.id = viewer.chatRoomId
					left join MatchRequest request on request.id = room.matchRequestId
					where room.id = n.targetId and n.targetType = 'CHAT_ROOM' and room.closedAt is null
						and viewer.userId = :userId and viewer.leftAt is null
						and exists (select membership.id from GroupMember membership
							join Group g on g.id = membership.groupId
							where membership.userId = :userId and membership.leftAt is null
								and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
								and ((room.roomType = com.domeet.backend.domain.chat.entity.ChatRoomType.GROUP
									and membership.groupId = room.groupId)
								or (room.roomType = com.domeet.backend.domain.chat.entity.ChatRoomType.OFFICIAL
									and request.status = com.domeet.backend.domain.matching.enums.MatchRequestStatus.MATCHED
									and membership.groupId in (request.requesterGroupId, request.targetGroupId))))
				) then n.targetId else null end as chatRoomId,
				case when exists (
					select request.id from MatchRequest request
					where request.id = n.targetId and n.targetType = 'MATCH_REQUEST'
						and request.status = com.domeet.backend.domain.matching.enums.MatchRequestStatus.VOTING
						and request.expiresAt > :now
						and exists (select membership.id from GroupMember membership
							where membership.userId = :userId and membership.leftAt is null
								and membership.groupId in (request.requesterGroupId, request.targetGroupId))
				) then n.targetId else null end as matchRequestId,
				case when n.targetType = 'USER_SANCTION' then n.targetId else null end as sanctionId
			from InboxNotification n
			where n.userId = :userId and n.expiresAt > :now and n.id < :beforeId
			order by n.id desc
			""")
	List<InboxRow> findInbox(long userId, Instant now, long beforeId, Pageable page);

	interface InboxRow {
		long getId();
		String getType();
		String getTitle();
		String getBody();
		Instant getCreatedAt();
		Instant getReadAt();
		Long getChatRoomId();
		Long getMatchRequestId();
		Long getSanctionId();
	}
}
