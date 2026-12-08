package com.domeet.backend.domain.group.service;

import java.time.Instant;

public interface GroupMemberAddedEffects {
	void invalidateSharedVotingEligibility(long groupId, long userId, Instant joinedAt);
}
