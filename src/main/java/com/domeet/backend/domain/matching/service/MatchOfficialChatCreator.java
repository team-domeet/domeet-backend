package com.domeet.backend.domain.matching.service;

import java.time.Instant;

public interface MatchOfficialChatCreator {
	void create(long matchRequestId, long requesterGroupId, long targetGroupId, Instant matchedAt);
}
