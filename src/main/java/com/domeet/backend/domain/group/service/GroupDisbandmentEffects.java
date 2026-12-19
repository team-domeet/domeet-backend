package com.domeet.backend.domain.group.service;

import java.time.Instant;

public interface GroupDisbandmentEffects {
	void endActiveVotes(long groupId, Instant disbandedAt);
	void removeFromDiscovery(long groupId);
}
