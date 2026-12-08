package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.matching.service.MatchRequestService;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupMemberAddedEffects implements GroupMemberAddedEffects {
	private final MatchRequestService matching;

	public DevelopmentGroupMemberAddedEffects(MatchRequestService matching) {
		this.matching = matching;
	}

	@Override
	public void invalidateSharedVotingEligibility(long groupId, long userId, Instant joinedAt) {
		matching.invalidateSharedVotingEligibility(groupId, userId, joinedAt);
	}
}
