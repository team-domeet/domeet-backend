package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.group.entity.Group;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import java.util.Objects;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;

@Service
public class GroupActingLeadership {
	private final GroupMemberRepository members;
	private final GroupRepository groups;
	private final UserRepository users;

	public GroupActingLeadership(GroupMemberRepository members, GroupRepository groups, UserRepository users) {
		this.members = members;
		this.groups = groups;
		this.users = users;
	}

	public boolean canActAsRegularLeader(Group group, Instant now) {
		return group.getLeaderUserId() != null
				&& members.findActingLeadershipCandidates(group.getId(), now).contains(group.getLeaderUserId());
	}

	public boolean canManageLockedGroup(Group group, long userId, Instant now) {
		reconcileLockedGroup(group, now);
		return group.isRegularLeader(userId) || Objects.equals(group.getActingLeaderUserId(), userId);
	}

	// Callers hold the group lock across the membership or restriction change and this recalculation.
	public void reconcileLockedGroup(Group group, Instant now) {
		if (group.getLeaderUserId() == null) {
			fillVacantLeadership(group, now);
			return;
		}
		group.assignActingLeader(effectiveActingLeader(group, now));
	}

	// 권한 미리보기는 그룹장을 새로 임명하지 않는다. 변경 요청은 잠금 아래 다시 검증한다.
	public Long effectiveActingLeader(Group group, Instant now) {
		var candidates = members.findActingLeadershipCandidates(group.getId(), now);
		if (group.getLeaderUserId() == null || candidates.contains(group.getLeaderUserId())) {
			return null;
		}
		if (group.getActingLeaderUserId() != null && candidates.contains(group.getActingLeaderUserId())) {
			return group.getActingLeaderUserId();
		}
		return candidates.isEmpty() ? null : candidates.getFirst();
	}

	private void fillVacantLeadership(Group group, Instant now) {
		for (long candidate : members.findActingLeadershipCandidates(group.getId(), now)) {
			// Reject contention instead of waiting on a user-first operation that needs this group lock.
			try {
				if (users.lockActiveSuccessionCandidate(candidate).isEmpty()) {
					continue;
				}
			} catch (PessimisticLockingFailureException exception) {
				throw new CustomException(ErrorCode.PERMANENT_SANCTION_GROUP_CONFLICT, exception);
			}
			if (groups.countByLeaderUserIdAndStatus(candidate, GroupStatus.ACTIVE) < 3) {
				group.transferLeadership(candidate);
				groups.flush();
				return;
			}
		}
	}
}
