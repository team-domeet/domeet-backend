package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class UnavailableGroupDepartureEffects implements GroupDepartureEffects {
	@Override
	public void removeChatAccess(long groupId, long userId) {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}

	@Override
	public void removeVotingEligibility(long groupId, long userId, Instant leftAt) {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}
}
