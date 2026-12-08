package com.domeet.backend.domain.matching.service;

import java.util.OptionalLong;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentCurrentGroupSelection implements CurrentGroupSelection {

	@Override
	public OptionalLong findCurrentGroupId(long userId) {
		return OptionalLong.empty();
	}
}
