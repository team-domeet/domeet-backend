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
	public static final String DELETED_CONTENT = "삭제된 메시지입니다.";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "chat_room_id", nullable = false, updatable = false)
	private Long chatRoomId;
	@Column(name = "sender_participant_id", nullable = false, updatable = false)
	private Long senderParticipantId;
	@Column(name = "client_message_id", nullable = false, updatable = false)
	private UUID clientMessageId;
	@Column(columnDefinition = "text")
	private String content;
	private short imageCount;
	private String imageDigest;
	@Column(name = "is_deleted", nullable = false)
	private boolean deleted;
	@Column(name = "deleted_at")
	private Instant deletedAt;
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

	public static ChatMessage photo(long roomId, long senderId, UUID clientMessageId, short imageCount,
			String imageDigest, Instant at) {
		var message = new ChatMessage(roomId, senderId, clientMessageId, "사진", at);
		message.imageCount = imageCount;
		message.imageDigest = imageDigest;
		return message;
	}

	public int getImageCount() {
		return imageCount;
	}

	public boolean matchesImages(String digest) {
		return digest.equals(imageDigest);
	}

	public String getContent() {
		return content;
	}

	public boolean isDeleted() {
		return deleted;
	}

	public boolean wasSentBy(long participantId) {
		return senderParticipantId == participantId;
	}

	public void deleteForEveryone(Instant deletedAt) {
		this.content = null;
		this.imageCount = 0;
		this.imageDigest = null;
		this.deleted = true;
		this.deletedAt = deletedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
