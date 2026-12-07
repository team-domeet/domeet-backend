package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupDiscoveryVisibility implements GroupDiscoveryVisibility {

	private final boolean allowAllFixture;

	public DevelopmentGroupDiscoveryVisibility(@Value("${domeet.group.mock.discovery-allow-all:false}") boolean allowAllFixture) {
		this.allowAllFixture = allowAllFixture;
	}

	@Override
	public void requireAvailable() {
		if (!allowAllFixture) {
			throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
		}
	}
}
