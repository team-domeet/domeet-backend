package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.user.repository.UserProfileRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class ProductionGroupMembershipIntegrations implements GroupMembershipEligibility {
	private final UserProfileRepository profiles;

	public ProductionGroupMembershipIntegrations(UserProfileRepository profiles) {
		this.profiles = profiles;
	}

	@Override
	public void requireEligible(long userId) {
		if (!profiles.existsById(userId)) {
			throw new CustomException(ErrorCode.GROUP_JOIN_FORBIDDEN);
		}
	}
}
