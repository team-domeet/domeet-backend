package com.domeet.backend.domain.group.service;

import java.time.Instant;

public interface GroupInformationUpdateEffects {
	void notifyActiveVoteParticipants(long groupId, Instant updatedAt);
}
