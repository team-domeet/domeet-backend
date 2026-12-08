package com.domeet.backend.domain.group.service;

import java.time.Instant;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupDepartureEffects implements GroupDepartureEffects {
	private final MatchRequestService matching;

	public DevelopmentGroupDepartureEffects(MatchRequestService matching) {
		this.matching = matching;
	}

	@Override
	public void removeVotingEligibility(long groupId, long userId, Instant leftAt) {
		matching.removeVotingEligibility(groupId, userId, leftAt);
	}
}
