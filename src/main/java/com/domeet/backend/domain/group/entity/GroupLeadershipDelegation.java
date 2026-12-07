package com.domeet.backend.domain.group.entity;

import com.domeet.backend.domain.group.enums.GroupLeadershipDelegationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "group_leadership_delegations")
public class GroupLeadershipDelegation {
	@Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
	@Column(name = "group_id", nullable = false) private Long groupId;
	@Column(name = "requester_user_id", nullable = false) private Long requesterUserId;
	@Column(name = "target_user_id", nullable = false) private Long targetUserId;
	@Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private GroupLeadershipDelegationStatus status;
	@Column(name = "expires_at", nullable = false) private Instant expiresAt;
	@Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
	@Column(name = "resolved_at") private Instant resolvedAt;

	protected GroupLeadershipDelegation() {}

	public GroupLeadershipDelegation(long groupId, long requesterUserId, long targetUserId, Instant createdAt, Instant expiresAt) {
		this.groupId = groupId;
		this.requesterUserId = requesterUserId;
		this.targetUserId = targetUserId;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
		this.status = GroupLeadershipDelegationStatus.PENDING;
	}

	public Long getId() { return id; }
	public long getGroupId() { return groupId; }
	public long getRequesterUserId() { return requesterUserId; }
	public long getTargetUserId() { return targetUserId; }
	public GroupLeadershipDelegationStatus getStatus() { return status; }
	public Instant getExpiresAt() { return expiresAt; }

	public void resolve(GroupLeadershipDelegationStatus status, Instant resolvedAt) {
		if (this.status != GroupLeadershipDelegationStatus.PENDING) throw new IllegalStateException("Delegation already resolved");
		this.status = status;
		this.resolvedAt = resolvedAt;
	}
}
