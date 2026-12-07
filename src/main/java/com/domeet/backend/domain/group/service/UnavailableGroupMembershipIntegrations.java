package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class UnavailableGroupMembershipIntegrations implements GroupMembershipEligibility {

	@Override
	public void requireEligible(long userId) {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}
}
