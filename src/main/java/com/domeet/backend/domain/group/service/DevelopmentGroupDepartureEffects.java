package com.domeet.backend.domain.group.service;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupDepartureEffects implements GroupDepartureEffects {
	private static final Logger log = LoggerFactory.getLogger(DevelopmentGroupDepartureEffects.class);

	@Override
	public void removeChatAccess(long groupId, long userId) {
		log.info("group-mock: chat access removal requested for group {} and member {}; no chat data is changed", groupId, userId);
	}

	@Override
	public void removeVotingEligibility(long groupId, long userId, Instant leftAt) {
		log.info("group-mock: voting eligibility removal requested for group {} and member {} at {}; no voting data is changed",
				groupId, userId, leftAt);
	}
}
