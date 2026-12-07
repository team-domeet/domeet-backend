package com.domeet.backend.domain.group.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "group_members")
public class GroupMember {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "group_id", nullable = false)
	private Long groupId;
	@Column(name = "user_id", nullable = false)
	private Long userId;
	@Column(name = "joined_at", nullable = false)
	private Instant joinedAt;
	@Column(name = "left_at")
	private Instant leftAt;
	@Column(name = "leave_reason", length = 20)
	private String leaveReason;
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected GroupMember() {
	}

	public GroupMember(long groupId, long userId, Instant joinedAt) {
		this.groupId = groupId;
		this.userId = userId;
		this.joinedAt = joinedAt;
		this.createdAt = joinedAt;
	}

	public void leave(Instant leftAt, String reason) {
		if (this.leftAt != null) throw new IllegalStateException("Membership already ended");
		this.leftAt = leftAt;
		this.leaveReason = reason;
	}
}
