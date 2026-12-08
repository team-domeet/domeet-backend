package com.domeet.backend.domain.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "group_chat_rooms")
public class GroupChatRoom {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "group_id", nullable = false, updatable = false)
	private Long groupId;
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected GroupChatRoom() {
	}

	public GroupChatRoom(long groupId, Instant createdAt) {
		this.groupId = groupId;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getGroupId() {
		return groupId;
	}
}
