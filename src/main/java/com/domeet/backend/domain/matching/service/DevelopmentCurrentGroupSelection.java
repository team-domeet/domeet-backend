package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import com.domeet.backend.domain.group.repository.UserGroupContextRepository;
import java.util.OptionalLong;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentCurrentGroupSelection implements CurrentGroupSelection {
	private final GroupMemberRepository members;
	private final UserGroupContextRepository contexts;

	public DevelopmentCurrentGroupSelection(GroupMemberRepository members, UserGroupContextRepository contexts) {
		this.members = members;
		this.contexts = contexts;
	}

	@Override
	public OptionalLong findCurrentGroupId(long userId) {
		var selectedGroupId = contexts.findGroupIdByUserId(userId);
		if (selectedGroupId.isPresent()) {
			return OptionalLong.of(selectedGroupId.get());
		}
		return members.findActiveGroupIdsNewestFirst(userId).stream().mapToLong(Long::longValue).findFirst();
	}
}
