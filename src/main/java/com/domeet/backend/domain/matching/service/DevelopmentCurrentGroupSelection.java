package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.group.repository.GroupMemberRepository;
import java.util.OptionalLong;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentCurrentGroupSelection implements CurrentGroupSelection {
	private final GroupMemberRepository members;

	public DevelopmentCurrentGroupSelection(GroupMemberRepository members) {
		this.members = members;
	}

	@Override
	public OptionalLong findCurrentGroupId(long userId) {
		return members.findActiveGroupIdsNewestFirst(userId).stream().mapToLong(Long::longValue).findFirst();
	}
}
