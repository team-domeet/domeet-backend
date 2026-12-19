package com.domeet.backend.domain.chat.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_view_presence")
public class ChatViewPresence {
	@Id
	private UUID sessionId;
	private long participantId;
	private UUID viewId;
	private Instant expiresAt;

	protected ChatViewPresence() {
	}
}
