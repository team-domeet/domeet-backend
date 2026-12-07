package com.domeet.backend.domain.group.service;

import java.time.Instant;

public interface GroupDepartureEffects {
	void removeChatAccess(long groupId, long userId);
	void removeVotingEligibility(long groupId, long userId, Instant leftAt);
}
