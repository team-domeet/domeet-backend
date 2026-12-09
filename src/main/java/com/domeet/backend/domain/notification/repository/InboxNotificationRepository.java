package com.domeet.backend.domain.notification.repository;

import com.domeet.backend.domain.notification.entity.InboxNotification;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface InboxNotificationRepository extends JpaRepository<InboxNotification, Long> {
	@Query("""
			select n.id as id, n.type as type, n.title as title, n.body as body, n.createdAt as createdAt, n.readAt as readAt,
				case when exists (
					select viewer.id from GroupChatMember viewer
					join GroupChatRoom room on room.id = viewer.chatRoomId
					join MatchRequest request on request.id = room.matchRequestId
					where room.id = n.targetId and n.targetType = 'CHAT_ROOM' and room.closedAt is null
						and request.status = com.domeet.backend.domain.matching.enums.MatchRequestStatus.MATCHED
						and viewer.userId = :userId and viewer.leftAt is null
						and exists (select membership.id from GroupMember membership
							where membership.userId = :userId and membership.leftAt is null
								and membership.groupId in (request.requesterGroupId, request.targetGroupId))
				) then n.targetId else null end as chatRoomId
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
	}
}
