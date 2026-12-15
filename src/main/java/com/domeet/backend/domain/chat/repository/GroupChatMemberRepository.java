package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupChatMemberRepository extends JpaRepository<GroupChatMember, Long> {
	@org.springframework.data.jpa.repository.Query("""
			select distinct p.userId from GroupChatMember p
			where p.chatRoomId = :roomId and p.leftAt is null order by p.userId
			""")
	List<Long> findCurrentParticipantIds(long roomId);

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
