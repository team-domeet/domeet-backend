package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.group.repository.UserGroupContextRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MyGroupService {

	private final LoginSessionService sessions;
	private final GroupRepository groups;
	private final GroupMemberRepository members;
	private final UserGroupContextRepository contexts;

	public MyGroupService(LoginSessionService sessions, GroupRepository groups, GroupMemberRepository members,
			UserGroupContextRepository contexts) {
		this.sessions = sessions;
		this.groups = groups;
		this.members = members;
		this.contexts = contexts;
	}

	@Transactional
	public MyGroups getMyGroups(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		var activeGroups = members.findActiveGroupContexts(userId);
		Long selectedGroupId = contexts.findGroupIdByUserId(userId).orElse(null);
		if (activeGroups.isEmpty()) {
			if (selectedGroupId != null) {
				contexts.deleteIfCurrent(userId, selectedGroupId);
			}
			return new MyGroups(null, List.of());
		}

		long defaultGroupId = activeGroups.getFirst().getGroupId();
		if (selectedGroupId == null) {
			contexts.insertIfAbsent(userId, defaultGroupId);
		} else {
			Long storedSelection = selectedGroupId;
			if (activeGroups.stream().noneMatch(group -> group.getGroupId().equals(storedSelection))) {
				contexts.replaceIfCurrent(userId, storedSelection, defaultGroupId);
			}
		}

		selectedGroupId = contexts.findGroupIdByUserId(userId).orElse(null);
		Long resolvedSelection = selectedGroupId;
		var items = activeGroups.stream()
				.map(group -> new GroupItem(group.getGroupId(), group.getName(), group.getProfileImageKey(), group.getJoinedAt(),
						group.getGroupId().equals(resolvedSelection)))
				.toList();
		return new MyGroups(activeGroups.stream().anyMatch(group -> group.getGroupId().equals(resolvedSelection))
				? resolvedSelection : null, items);
	}

	@Transactional
	public long selectGroup(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		members.lockActiveMembership(groupId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));
		contexts.choose(userId, groupId);
		return groupId;
	}

	public record MyGroups(Long selectedGroupId, List<GroupItem> groups) {
	}

	public record GroupItem(long groupId, String name, String profileImageKey, Instant joinedAt, boolean isSelected) {
	}
}
