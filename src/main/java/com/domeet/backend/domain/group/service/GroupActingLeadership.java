package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class GroupActingLeadership {
	private final GroupMemberRepository members;

	public GroupActingLeadership(GroupMemberRepository members) {
		this.members = members;
	}

	public boolean canActAsRegularLeader(Group group, Instant now) {
		return members.findActingLeadershipCandidates(group.getId(), now).contains(group.getLeaderUserId());
	}

	public boolean canManageLockedGroup(Group group, long userId, Instant now) {
		reconcileLockedGroup(group, now);
		return group.getLeaderUserId() == userId || Objects.equals(group.getActingLeaderUserId(), userId);
	}

	// Callers hold the group lock across the membership or restriction change and this recalculation.
	public void reconcileLockedGroup(Group group, Instant now) {
		var candidates = members.findActingLeadershipCandidates(group.getId(), now);
		if (candidates.contains(group.getLeaderUserId())) {
			group.assignActingLeader(null);
		} else if (group.getActingLeaderUserId() == null || !candidates.contains(group.getActingLeaderUserId())) {
			group.assignActingLeader(candidates.isEmpty() ? null : candidates.getFirst());
		}
	}
}
