package com.domeet.backend.domain.matching.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.OptionalLong;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class UnavailableCurrentGroupSelection implements CurrentGroupSelection {

	@Override
	public OptionalLong findCurrentGroupId(long userId) {
		throw new CustomException(ErrorCode.MATCH_INTEGRATION_UNAVAILABLE);
	}
}
