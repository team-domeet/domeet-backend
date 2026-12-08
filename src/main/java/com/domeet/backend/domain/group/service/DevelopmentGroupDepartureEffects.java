package com.domeet.backend.domain.group.service;

import java.time.Instant;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupDepartureEffects implements GroupDepartureEffects, GroupMemberAddedEffects {
	private final MatchRequestService matching;

	public DevelopmentGroupDepartureEffects(MatchRequestService matching) {
		this.matching = matching;
	}

	@Override
	public void removeVotingEligibility(long groupId, long userId, Instant leftAt) {
		matching.removeVotingEligibility(groupId, userId, leftAt);
	}

	@Override
	public void invalidateSharedVotingEligibility(long groupId, long userId, Instant joinedAt) {
		matching.invalidateSharedVotingEligibility(groupId, userId, joinedAt);
	}
}
