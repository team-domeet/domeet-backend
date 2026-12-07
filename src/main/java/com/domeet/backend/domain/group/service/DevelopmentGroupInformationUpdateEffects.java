package com.domeet.backend.domain.group.service;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupInformationUpdateEffects implements GroupInformationUpdateEffects {
	private static final Logger log = LoggerFactory.getLogger(DevelopmentGroupInformationUpdateEffects.class);

	@Override
	public void notifyActiveVoteParticipants(long groupId, Instant updatedAt) {
		log.info("group-mock: active vote information update requested for group {} at {}; no vote or notification data is changed", groupId, updatedAt);
	}
}
