package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupChatMemberRepository extends JpaRepository<GroupChatMember, Long> {
	@org.springframework.data.jpa.repository.Query("""
			select distinct p.userId from GroupChatMember p
			where p.chatRoomId = :roomId and p.leftAt is null order by p.userId
			""")
	List<Long> findCurrentParticipantIds(long roomId);

	@org.springframework.data.jpa.repository.Query(value = """
			SELECT p.user_id FROM group_chat_members p
			JOIN users u ON u.id = p.user_id AND u.status = 'ACTIVE'
			JOIN group_chat_rooms room ON room.id = p.chat_room_id AND room.closed_at IS NULL
			LEFT JOIN match_requests request ON request.id = room.match_request_id
			WHERE p.chat_room_id = :roomId AND p.left_at IS NULL AND p.user_id <> :senderId
			  AND EXISTS (SELECT 1 FROM group_members member JOIN groups g ON g.id = member.group_id
			      WHERE member.user_id = p.user_id AND member.left_at IS NULL AND g.status = 'ACTIVE'
			        AND ((room.room_type = 'GROUP' AND g.id = room.group_id)
			          OR (room.room_type = 'OFFICIAL' AND request.status = 'MATCHED'
			            AND g.id IN (request.requester_group_id, request.target_group_id))))
			  AND NOT EXISTS (SELECT 1 FROM user_sanctions restriction WHERE restriction.user_id = p.user_id
			      AND restriction.status = 'ACTIVE' AND restriction.starts_at <= :now
			      AND (restriction.ends_at IS NULL OR restriction.ends_at > :now))
			ORDER BY p.user_id
			""", nativeQuery = true)
	List<Long> findMessageNotificationRecipients(long roomId, long senderId, Instant now);

	Optional<GroupChatMember> findByChatRoomIdAndUserIdAndLeftAtIsNull(long chatRoomId, long userId);

	Optional<GroupChatMember> findFirstByChatRoomIdAndUserIdOrderByJoinedAtDescIdDesc(long chatRoomId, long userId);

	@org.springframework.data.jpa.repository.Query("""
			select departed.userId as userId, profile.nickname as nickname, profile.profileImageKey as profileImageKey
			from GroupChatMember departed
			join User account on account.id = departed.userId
			left join UserProfile profile on profile.userId = departed.userId
			where departed.chatRoomId = :roomId
				and departed.leaveReason = com.domeet.backend.domain.chat.entity.ChatLeaveReason.VOLUNTARY
				and account.status = com.domeet.backend.domain.user.enums.UserStatus.ACTIVE
				and not exists (select later.id from GroupChatMember later
					where later.chatRoomId = departed.chatRoomId and later.userId = departed.userId
						and (later.joinedAt > departed.joinedAt or (later.joinedAt = departed.joinedAt and later.id > departed.id)))
				and exists (select target.id from GroupMember target
					join Group g on g.id = target.groupId
					where target.userId = departed.userId and target.groupId in :groupIds
						and target.leftAt is null and target.joinedAt <= departed.leftAt
						and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
						and exists (select inviter.id from GroupMember inviter where inviter.groupId = target.groupId
							and inviter.userId = :inviterUserId and inviter.leftAt is null))
			order by departed.leftAt desc, departed.id desc
			""")
	List<ReinviteCandidateRow> findReinviteCandidates(long roomId, long inviterUserId, List<Long> groupIds);

	interface ReinviteCandidateRow {
		long getUserId();
		String getNickname();
		String getProfileImageKey();
	}

	@org.springframework.data.jpa.repository.Query("""
			select count(member) from GroupChatMember member, User account
			where member.chatRoomId = :roomId and member.leftAt is null and member.userId <> :departingUserId
			and account.id = member.userId and account.status = com.domeet.backend.domain.user.enums.UserStatus.ACTIVE
			and exists (select groupMember.id from GroupMember groupMember
				where groupMember.groupId = :groupId and groupMember.userId = member.userId and groupMember.leftAt is null)
			""")
	long countActiveParticipantsFromGroupExcluding(long roomId, long groupId, long departingUserId);
}
