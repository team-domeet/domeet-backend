package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.GroupChatRoom;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.user.enums.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupChatRoomRepository extends JpaRepository<GroupChatRoom, Long> {
	Optional<GroupChatRoom> findByGroupId(long groupId);

	Optional<GroupChatRoom> findByMatchRequestId(long matchRequestId);


	@Query("""
			select room.id as roomId, g.id as groupId, g.name as groupName, g.profileImageKey as profileImageKey,
				'GROUP' as roomType, null as matchRequestId, room.createdAt as roomCreatedAt,
				latest.content as lastMessagePreview, latest.createdAt as lastMessageAt,
				profile.nickname as participantNickname, profile.profileImageKey as participantProfileImageKey,
				(select count(message.id) from ChatMessage message
				 join GroupChatMember sender on sender.id = message.senderParticipantId
				 where message.chatRoomId = room.id and sender.userId <> :userId
				 and message.createdAt >= member.joinedAt
				 and (lastRead.id is null or message.createdAt > lastRead.createdAt
				  or (message.createdAt = lastRead.createdAt and message.id > lastRead.id))) as unreadCount
			from GroupChatMember member
			join GroupChatRoom room on room.id = member.chatRoomId
			join Group g on g.id = room.groupId
			join GroupChatMember participant on participant.chatRoomId = room.id and participant.leftAt is null
			join User account on account.id = participant.userId and account.status = :userStatus
			left join UserProfile profile on profile.userId = participant.userId
			left join ChatReadPosition position on position.participantId = member.id
			left join position.lastReadMessage lastRead
			left join lateral (
				select case when blocked.blockedUserId is not null then '차단한 사용자의 메시지예요.'
					else message.content end as content, message.createdAt as createdAt
				from ChatMessage message
				join GroupChatMember author on author.id = message.senderParticipantId
				left join UserBlock blocked on blocked.blockerUserId = :userId and blocked.blockedUserId = author.userId
				where message.chatRoomId = room.id and message.createdAt >= member.joinedAt
				order by message.createdAt desc, message.id desc
				limit 1
			) latest
			where member.userId = :userId and member.leftAt is null and room.closedAt is null and g.status = :status
			and exists (
				select 1 from GroupMember membership
				where membership.groupId = g.id and membership.userId = :userId and membership.leftAt is null
			)
			and exists (
				select 1 from GroupMember membership
				where membership.groupId = g.id and membership.userId = participant.userId and membership.leftAt is null
			)
			order by latest.createdAt desc nulls last, room.createdAt desc, room.id desc, participant.joinedAt, participant.id
			""")
	List<RoomParticipantRow> findRoomParticipantsForMember(@Param("userId") long userId, @Param("status") GroupStatus status,
			@Param("userStatus") UserStatus userStatus);

	@Query(value = """
			SELECT room.id AS roomId, NULL::BIGINT AS groupId, '공식 매칭' AS groupName, NULL::VARCHAR AS profileImageKey,
				'OFFICIAL' AS roomType, request.id AS matchRequestId, room.created_at AS roomCreatedAt,
				latest.content AS lastMessagePreview, latest.created_at AS lastMessageAt,
				profile.nickname AS participantNickname, profile.profile_image_key AS participantProfileImageKey,
				(SELECT count(message.id) FROM chat_messages message
				 JOIN group_chat_members sender ON sender.id = message.sender_participant_id
				 LEFT JOIN chat_read_positions position ON position.participant_id = member.id
				 LEFT JOIN chat_messages last_read ON last_read.id = position.last_read_message_id
				 WHERE message.chat_room_id = room.id AND sender.user_id <> :userId
				 AND message.created_at >= member.joined_at
				 AND (last_read.id IS NULL OR message.created_at > last_read.created_at
				 OR (message.created_at = last_read.created_at AND message.id > last_read.id))) AS unreadCount
			FROM group_chat_members member
			JOIN group_chat_rooms room ON room.id = member.chat_room_id AND room.room_type = 'OFFICIAL' AND room.closed_at IS NULL
			JOIN match_requests request ON request.id = room.match_request_id AND request.status = 'MATCHED'
			JOIN group_chat_members participant ON participant.chat_room_id = room.id AND participant.left_at IS NULL
			JOIN users account ON account.id = participant.user_id AND account.status = :userStatus
			LEFT JOIN user_profiles profile ON profile.user_id = participant.user_id
			LEFT JOIN LATERAL (
				SELECT CASE WHEN blocked.blocked_user_id IS NOT NULL THEN '차단한 사용자의 메시지예요.'
					ELSE message.content END AS content, message.created_at
				FROM chat_messages message
				JOIN group_chat_members author ON author.id = message.sender_participant_id
				LEFT JOIN user_blocks blocked ON blocked.blocker_user_id = :userId AND blocked.blocked_user_id = author.user_id
				WHERE message.chat_room_id = room.id AND message.created_at >= member.joined_at
				ORDER BY message.created_at DESC, message.id DESC LIMIT 1) latest ON TRUE
			WHERE member.user_id = :userId AND member.left_at IS NULL
			AND EXISTS (SELECT 1 FROM group_members gm WHERE gm.user_id = :userId AND gm.left_at IS NULL
				AND gm.group_id IN (request.requester_group_id, request.target_group_id))
			AND EXISTS (SELECT 1 FROM group_members gm WHERE gm.user_id = participant.user_id AND gm.left_at IS NULL
				AND gm.group_id IN (request.requester_group_id, request.target_group_id))
			ORDER BY latest.created_at DESC NULLS LAST, room.created_at DESC, room.id DESC, participant.joined_at, participant.id
			""", nativeQuery = true)
	List<RoomParticipantRow> findOfficialRoomParticipantsForMember(@Param("userId") long userId,
			@Param("userStatus") String userStatus);

	interface RoomParticipantRow {
		long getRoomId();
		Long getGroupId();
		String getRoomType();
		Long getMatchRequestId();
		Instant getRoomCreatedAt();
		String getGroupName();
		String getProfileImageKey();
		long getUnreadCount();
		String getParticipantNickname();
		String getParticipantProfileImageKey();
		String getLastMessagePreview();
		Instant getLastMessageAt();
	}
}
