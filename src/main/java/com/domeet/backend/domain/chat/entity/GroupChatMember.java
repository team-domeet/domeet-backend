package com.domeet.backend.domain.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "group_chat_members")
public class GroupChatMember {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "chat_room_id", nullable = false, updatable = false)
	private Long chatRoomId;
	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;
	@Column(name = "joined_at", nullable = false, updatable = false)
	private Instant joinedAt;
	@Column(name = "left_at")
	private Instant leftAt;
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public void leave(Instant leftAt) {
		this.leftAt = leftAt;
	}

	protected GroupChatMember() {
	}

	public Long getId() {
		return id;
	}

	public long getUserId() {
		return userId;
	}

	public Instant getJoinedAt() {
		return joinedAt;
	}

	public GroupChatMember(long chatRoomId, long userId, Instant joinedAt) {
		this.chatRoomId = chatRoomId;
		this.userId = userId;
		this.joinedAt = joinedAt;
		this.createdAt = joinedAt;
	}
}
