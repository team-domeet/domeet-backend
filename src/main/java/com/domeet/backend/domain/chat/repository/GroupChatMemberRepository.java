package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupChatMemberRepository extends JpaRepository<GroupChatMember, Long> {
	Optional<GroupChatMember> findByChatRoomIdAndUserIdAndLeftAtIsNull(long chatRoomId, long userId);

	Optional<GroupChatMember> findFirstByChatRoomIdAndUserIdOrderByJoinedAtDescIdDesc(long chatRoomId, long userId);

	@org.springframework.data.jpa.repository.Query("""
			select count(member) from GroupChatMember member, User account
			where member.chatRoomId = :roomId and member.leftAt is null and member.userId <> :departingUserId
			and account.id = member.userId and account.status = com.domeet.backend.domain.user.enums.UserStatus.ACTIVE
			and exists (select groupMember.id from GroupMember groupMember
				where groupMember.groupId = :groupId and groupMember.userId = member.userId and groupMember.leftAt is null)
			""")
	long countActiveParticipantsFromGroupExcluding(long roomId, long groupId, long departingUserId);
}
