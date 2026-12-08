package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.group.service.GroupDepartureEffects;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class MatchGroupDepartureEffects implements GroupDepartureEffects {
	private final MatchRequestService matching;

	public MatchGroupDepartureEffects(MatchRequestService matching) {
		this.matching = matching;
	}

	@Override
	public void removeVotingEligibility(long groupId, long userId, Instant leftAt) {
		matching.removeVotingEligibility(groupId, userId, leftAt);
	}
}
