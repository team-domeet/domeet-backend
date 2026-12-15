package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.group.repository.UserGroupContextRepository;
import java.util.OptionalLong;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class PersistentCurrentGroupSelection implements CurrentGroupSelection {

	private final UserGroupContextRepository contexts;

	public PersistentCurrentGroupSelection(UserGroupContextRepository contexts) {
		this.contexts = contexts;
	}

	@Override
	public OptionalLong findCurrentGroupId(long userId) {
		return contexts.findGroupIdByUserId(userId).map(OptionalLong::of).orElseGet(OptionalLong::empty);
	}
}
