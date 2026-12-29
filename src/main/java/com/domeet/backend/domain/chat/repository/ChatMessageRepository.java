package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.ChatMessage;
import com.domeet.backend.domain.group.enums.GroupStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
	@Modifying(flushAutomatically = true)
	@Query("""
			update ChatMessage m set m.content = null, m.imageCount = 0, m.imageDigest = null, m.deleted = true,
				m.deletedAt = case when m.createdAt > :closedAt then m.createdAt else :closedAt end
			where m.chatRoomId = :roomId and m.deleted = false
			""")
	void redactClosedRoom(long roomId, Instant closedAt);

	Optional<ChatMessage> findByChatRoomIdAndSenderParticipantIdAndClientMessageId(
			long chatRoomId, long senderParticipantId, UUID clientMessageId);

	Optional<ChatMessage> findByIdAndChatRoomIdAndCreatedAtGreaterThanEqual(long id, long roomId, Instant joinedAt);

	// Keep the access check and message page in the same database snapshot; a null message ID means an authorized empty page.
	String MESSAGE_FIELDS = """
			select message.id as id,
				case when authorAccount.status = com.domeet.backend.domain.user.enums.UserStatus.WITHDRAWN
					then null else sender.userId end as senderUserId,
				message.content as content, message.createdAt as createdAt,
				message.imageCount as imageCount, message.deleted as deleted,
				case when sender.userId = viewer.userId then true else false end as mine,
				case when message.senderParticipantId = viewer.id then true else false end as ownMessage,
				(select count(recipient.id) from GroupChatMember recipient
				 left join ChatReadPosition position on position.participantId = recipient.id
				 left join position.lastReadMessage lastRead
				 where recipient.chatRoomId = room.id and recipient.userId <> sender.userId
				 and recipient.joinedAt <= message.createdAt
				 and (recipient.leftAt is null or message.createdAt < recipient.leftAt)
				 and (lastRead.id is null or lastRead.createdAt < message.createdAt
				  or (lastRead.createdAt = message.createdAt and lastRead.id < message.id))) as unreadParticipantCount
			""";
	String ACTIVE_ROOM = """
			from GroupChatMember viewer
			join GroupChatRoom room on room.id = viewer.chatRoomId
			left join Group g on g.id = room.groupId
			left join MatchRequest match on match.id = room.matchRequestId
			""";
	String ACTIVE_VIEWER = """
			left join GroupChatMember sender on sender.id = message.senderParticipantId
			left join User authorAccount on authorAccount.id = sender.userId
			where room.id = :roomId and viewer.userId = :userId and viewer.leftAt is null
				and exists (
					select 1 from GroupMember membership
					where membership.userId = :userId and membership.leftAt is null
				and (membership.groupId = room.groupId or membership.groupId = match.requesterGroupId
					or membership.groupId = match.targetGroupId)
				)
			and ((room.roomType = com.domeet.backend.domain.chat.entity.ChatRoomType.GROUP and g.status = :status)
				or (room.roomType = com.domeet.backend.domain.chat.entity.ChatRoomType.OFFICIAL
				and room.closedAt is null and match.status = com.domeet.backend.domain.matching.enums.MatchRequestStatus.MATCHED))
			""";

	@Query(MESSAGE_FIELDS + ", firstUnread.id as firstUnreadMessageId " + ACTIVE_ROOM + """
			left join ChatReadPosition viewerPosition on viewerPosition.participantId = viewer.id
			left join viewerPosition.lastReadMessage viewerLastRead
			left join lateral (
				select unread.id as id
				from ChatMessage unread
				join GroupChatMember author on author.id = unread.senderParticipantId
				where :firstPage = true and unread.chatRoomId = room.id and author.userId <> viewer.userId
					and unread.createdAt >= viewer.joinedAt
					and (viewerLastRead.id is null or unread.createdAt > viewerLastRead.createdAt
						or (unread.createdAt = viewerLastRead.createdAt and unread.id > viewerLastRead.id))
				order by unread.createdAt asc, unread.id asc
				limit 1
			) firstUnread
			left join ChatMessage message on message.chatRoomId = room.id and message.createdAt >= viewer.joinedAt
				and (:firstPage = true or message.createdAt < :beforeTime
					or (message.createdAt = :beforeTime and message.id < :beforeId))
			""" + ACTIVE_VIEWER + """
			order by message.createdAt desc, message.id desc
			""")
	List<HistoryPageRow> findVisibleHistory(@Param("roomId") long roomId, @Param("userId") long userId,
			@Param("status") GroupStatus status, @Param("firstPage") boolean firstPage,
			@Param("beforeTime") Instant beforeTime, @Param("beforeId") long beforeId, Pageable pageable);

	interface HistoryPageRow extends HistoryRow {
		Long getFirstUnreadMessageId();
	}

	@Query(MESSAGE_FIELDS + ", anchor.id as anchorId " + ACTIVE_ROOM + """
			left join ChatMessage anchor on anchor.id = :afterMessageId and anchor.chatRoomId = room.id
				and anchor.createdAt >= viewer.joinedAt
			left join ChatMessage message on message.chatRoomId = room.id and message.createdAt >= viewer.joinedAt
				and (message.createdAt > anchor.createdAt
					or (message.createdAt = anchor.createdAt and message.id > anchor.id))
			""" + ACTIVE_VIEWER + """
			order by message.createdAt asc, message.id asc
			""")
	List<SyncRow> findMessagesAfter(@Param("roomId") long roomId, @Param("userId") long userId,
			@Param("status") GroupStatus status, @Param("afterMessageId") long afterMessageId, Pageable pageable);

	interface SyncRow extends HistoryRow {
		Long getAnchorId();
	}

	@Query(MESSAGE_FIELDS + ACTIVE_ROOM + """
			left join ChatMessage message on message.chatRoomId = room.id and message.createdAt >= viewer.joinedAt
				and message.deleted = false and message.imageCount = 0 and locate(lower(:keyword), lower(message.content)) > 0
				and (:firstPage = true or message.createdAt < :beforeTime
					or (message.createdAt = :beforeTime and message.id < :beforeId))
			""" + ACTIVE_VIEWER + """
			order by message.createdAt desc, message.id desc
			""")
	List<HistoryRow> findSearchResults(long roomId, long userId, GroupStatus status, String keyword,
			boolean firstPage, Instant beforeTime, long beforeId, Pageable pageable);

	@Query(MESSAGE_FIELDS + ACTIVE_ROOM + """
			left join ChatMessage message on message.id = :messageId and message.chatRoomId = room.id
				and message.createdAt >= viewer.joinedAt and message.deleted = false and message.imageCount = 0 and message.content is not null
			""" + ACTIVE_VIEWER)
	Optional<HistoryRow> findSearchSource(long roomId, long userId, GroupStatus status, long messageId);

	@Query("select image.data " + ACTIVE_ROOM + """
			join ChatMessage message on message.id = :messageId and message.chatRoomId = room.id
				and message.createdAt >= viewer.joinedAt and message.deleted = false
			join ChatMessageImage image on image.messageId = message.id and image.displayOrder = :position
			""" + ACTIVE_VIEWER)
	Optional<byte[]> findVisibleImage(long roomId, long userId, GroupStatus status, long messageId, short position);

	@Query("select message.id " + ACTIVE_ROOM + """
			join ChatMessage message on message.chatRoomId = room.id and message.createdAt >= viewer.joinedAt
				and message.deleted = true and message.id in :messageIds
			""" + ACTIVE_VIEWER)
	List<Long> findVisibleDeletedIds(long roomId, long userId, GroupStatus status, List<Long> messageIds);

	interface HistoryRow {
		Long getId();
		Long getSenderUserId();
		String getContent();
		int getImageCount();
		boolean getDeleted();
		boolean getMine();
		boolean getOwnMessage();
		Instant getCreatedAt();
		long getUnreadParticipantCount();
	}
}
