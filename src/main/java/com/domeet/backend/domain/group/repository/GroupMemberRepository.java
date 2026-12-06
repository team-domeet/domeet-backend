package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.GroupMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {

	@Query("""
			select count(m) from GroupMember m, Group g
			where m.groupId = g.id and m.userId = :userId and m.leftAt is null
			and g.status = com.domeet.backend.domain.group.enums.GroupStatus.ACTIVE
			""")
	long countActiveMemberships(long userId);
}
