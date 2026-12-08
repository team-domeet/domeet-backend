package com.domeet.backend.domain.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "chat_read_positions")
public class ChatReadPosition {
	@Id
	@Column(name = "participant_id")
	private Long participantId;
	@Column(name = "chat_room_id", nullable = false, updatable = false)
	private Long chatRoomId;
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "last_read_message_id", nullable = false)
	private ChatMessage lastReadMessage;
	@Column(name = "last_read_at", nullable = false)
	private Instant lastReadAt;

	protected ChatReadPosition() {
	}

	public ChatReadPosition(long participantId, long chatRoomId, ChatMessage message, Instant readAt) {
		this.participantId = participantId;
		this.chatRoomId = chatRoomId;
		this.lastReadMessage = message;
		this.lastReadAt = readAt;
	}

	public void advanceTo(ChatMessage message, Instant readAt) {
		int timeComparison = message.getCreatedAt().compareTo(lastReadMessage.getCreatedAt());
		if (timeComparison > 0 || (timeComparison == 0 && message.getId() > lastReadMessage.getId())) {
			lastReadMessage = message;
			lastReadAt = readAt;
		}
	}
}
