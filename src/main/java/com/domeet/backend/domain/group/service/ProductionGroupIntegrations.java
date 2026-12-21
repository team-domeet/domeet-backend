package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.user.repository.UserProfileRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class ProductionGroupIntegrations implements GroupCreationEligibility, GroupPhotoAccess {
	private final UserProfileRepository profiles;
	private final GroupPhotoStorage photos;

	public ProductionGroupIntegrations(UserProfileRepository profiles, GroupPhotoStorage photos) {
		this.profiles = profiles;
		this.photos = photos;
	}

	@Override
	public void requireEligible(long userId) {
		if (!profiles.existsById(userId)) {
			throw new CustomException(ErrorCode.GROUP_CREATION_FORBIDDEN);
		}
	}

	@Override
	public void requireOwned(long userId, String imageKey) {
		photos.requireOwned(userId, imageKey);
	}
}
