package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class UnavailableGroupIntegrations implements GroupCreationEligibility, GroupPhotoAccess, GroupChatCreator {

	@Override
	public void requireEligible(long userId) {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}

	@Override
	public void requireOwned(long userId, String imageKey) {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}

	@Override
	public void create(long groupId, long leaderUserId) {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}
}
