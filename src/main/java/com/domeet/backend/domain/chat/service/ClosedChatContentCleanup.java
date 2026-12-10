package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.chat.repository.ChatMessageImageRepository;
import com.domeet.backend.domain.chat.repository.ChatMessageRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClosedChatContentCleanup {
	private final ChatMessageRepository messages;
	private final ChatMessageImageRepository images;

	public ClosedChatContentCleanup(ChatMessageRepository messages, ChatMessageImageRepository images) {
		this.messages = messages;
		this.images = images;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void removeContent(long roomId, Instant closedAt) {
		images.deleteForRoom(roomId);
		messages.redactClosedRoom(roomId, closedAt);
	}
}
