package com.domeet.backend.domain.group.service;

import java.time.Instant;

public interface GroupChatMemberAdder {
	void addMember(long groupId, long userId, Instant joinedAt);
}
