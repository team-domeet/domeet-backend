package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupMembershipIntegrations implements GroupMembershipEligibility {

	private final Set<Long> allowedUsers;

	public DevelopmentGroupMembershipIntegrations(@Value("${domeet.group.mock.allowed-user-ids:}") String allowedUsers) {
		this.allowedUsers = Arrays.stream(allowedUsers.split(",")).map(String::strip).filter(value -> !value.isEmpty())
				.map(Long::valueOf).collect(Collectors.toUnmodifiableSet());
	}

	@Override
	public void requireEligible(long userId) {
		if (!allowedUsers.contains(userId)) {
			throw new CustomException(ErrorCode.GROUP_JOIN_FORBIDDEN);
		}
	}
}
