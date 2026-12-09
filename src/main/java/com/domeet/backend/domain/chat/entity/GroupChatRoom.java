package com.domeet.backend.domain.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
	@Column(name = "group_id", updatable = false)
	private Long groupId;
	@Enumerated(EnumType.STRING)
	@Column(name = "room_type", nullable = false, updatable = false, length = 20)
	private ChatRoomType roomType;
	@Column(name = "match_request_id", updatable = false)
	private Long matchRequestId;
	@Column(name = "closed_at")
	private Instant closedAt;
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected GroupChatRoom() {
	}

	public GroupChatRoom(long groupId, Instant createdAt) {
		this.groupId = groupId;
		this.roomType = ChatRoomType.GROUP;
		this.createdAt = createdAt;
	}

	public static GroupChatRoom official(long matchRequestId, Instant createdAt) {
		var room = new GroupChatRoom();
		room.roomType = ChatRoomType.OFFICIAL;
		room.matchRequestId = matchRequestId;
		room.createdAt = createdAt;
		return room;
	}

	public Long getId() {
		return id;
	}

	public Long getGroupId() {
		return groupId;
	}

	public ChatRoomType getRoomType() {
		return roomType;
	}

	public Long getMatchRequestId() {
		return matchRequestId;
	}

	public boolean isClosed() {
		return closedAt != null;
	}

	public void close(Instant at) {
		if (closedAt == null) {
			closedAt = at;
		}
	}
}
