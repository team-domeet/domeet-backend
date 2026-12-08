package com.domeet.backend.domain.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_messages")
public class ChatMessage {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "chat_room_id", nullable = false, updatable = false)
	private Long chatRoomId;
	@Column(name = "sender_participant_id", nullable = false, updatable = false)
	private Long senderParticipantId;
	@Column(name = "client_message_id", nullable = false, updatable = false)
	private UUID clientMessageId;
	@Column(nullable = false, updatable = false, columnDefinition = "text")
	private String content;
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ChatMessage() {
	}

	public ChatMessage(long chatRoomId, long senderParticipantId, UUID clientMessageId, String content, Instant createdAt) {
		this.chatRoomId = chatRoomId;
		this.senderParticipantId = senderParticipantId;
		this.clientMessageId = clientMessageId;
		this.content = content;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public String getContent() {
		return content;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
