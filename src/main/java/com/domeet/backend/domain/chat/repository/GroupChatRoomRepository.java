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

	@Query("""
			select room.id as roomId, g.id as groupId, g.name as groupName, g.profileImageKey as profileImageKey,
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
				select message.content as content, message.createdAt as createdAt
				from ChatMessage message
				where message.chatRoomId = room.id and message.createdAt >= member.joinedAt
				order by message.createdAt desc, message.id desc
				limit 1
			) latest
			where member.userId = :userId and member.leftAt is null and g.status = :status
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

	interface RoomParticipantRow {
		long getRoomId();
		long getGroupId();
		String getGroupName();
		String getProfileImageKey();
		long getUnreadCount();
		String getParticipantNickname();
		String getParticipantProfileImageKey();
		String getLastMessagePreview();
		Instant getLastMessageAt();
	}
}
