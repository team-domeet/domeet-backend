package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.group.service.GroupMemberAddedEffects;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class MatchGroupMemberAddedEffects implements GroupMemberAddedEffects {
	private final MatchRequestService matching;

	public MatchGroupMemberAddedEffects(MatchRequestService matching) {
		this.matching = matching;
	}

	@Override
	public void invalidateSharedVotingEligibility(long groupId, long userId, Instant joinedAt) {
		matching.invalidateSharedVotingEligibility(groupId, userId, joinedAt);
	}
}
