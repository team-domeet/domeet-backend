package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupIntegrations implements GroupCreationEligibility, GroupPhotoAccess {
	private final Set<Long> allowedUsers;
	private final Map<String, Long> photoOwners;

	public DevelopmentGroupIntegrations(@Value("${domeet.group.mock.allowed-user-ids:}") String allowedUsers,
			@Value("${domeet.group.mock.photo-owners:}") String photoOwners) {
		this.allowedUsers = entries(allowedUsers).map(Long::valueOf).collect(Collectors.toUnmodifiableSet());
		this.photoOwners = entries(photoOwners).map(entry -> entry.split("=", 2))
				.collect(Collectors.toUnmodifiableMap(entry -> entry[0], entry -> Long.valueOf(entry[1])));
	}

	@Override
	public void requireEligible(long userId) {
		if (!allowedUsers.contains(userId)) {
			throw new CustomException(ErrorCode.GROUP_CREATION_FORBIDDEN);
		}
	}

	@Override
	public void requireOwned(long userId, String imageKey) {
		if (!Long.valueOf(userId).equals(photoOwners.get(imageKey))) {
			throw new CustomException(ErrorCode.INVALID_GROUP_PHOTO);
		}
	}

	private static java.util.stream.Stream<String> entries(String value) {
		return Arrays.stream(value.split(",")).map(String::strip).filter(entry -> !entry.isEmpty());
	}
}
