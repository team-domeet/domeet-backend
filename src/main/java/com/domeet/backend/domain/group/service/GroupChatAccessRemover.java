package com.domeet.backend.domain.group.service;

import java.time.Instant;

public interface GroupChatAccessRemover {
	void removeChatAccess(long groupId, long userId, Instant leftAt);

	void closeGroupRoom(long groupId, Instant closedAt);
}
