package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.GroupMember;
import com.domeet.backend.domain.user.enums.UserStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {

	@Query("""
			select count(m) from GroupMember m, Group g
			where m.groupId = g.id and m.userId = :userId and m.leftAt is null
			and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
			""")
	long countActiveMemberships(long userId);

	@Query("""
			select m.userId as userId, p.nickname as nickname, p.profileImageKey as profileImageKey
			from GroupMember m, User u, UserProfile p
			where m.groupId = :groupId and m.leftAt is null
				and u.id = m.userId and u.status = :status and p.userId = m.userId
			order by m.joinedAt, m.id
			""")
	List<MemberDetailRow> findActiveDetailByGroupId(long groupId, UserStatus status);

	interface MemberDetailRow {
		Long getUserId();
		String getNickname();
		String getProfileImageKey();
	}
}
