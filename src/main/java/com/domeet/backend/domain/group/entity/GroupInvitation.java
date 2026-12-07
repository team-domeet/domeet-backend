package com.domeet.backend.domain.group.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "group_invitations")
public class GroupInvitation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "group_id", nullable = false)
	private Long groupId;
	@Column(name = "inviter_user_id", nullable = false)
	private Long inviterUserId;
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "token_hash", nullable = false, unique = true, columnDefinition = "char(64)")
	private String tokenHash;
	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;
	@Column(name = "used_by")
	private Long usedBy;
	@Column(name = "used_at")
	private Instant usedAt;
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected GroupInvitation() {
	}

	public GroupInvitation(long groupId, long inviterUserId, String tokenHash, Instant expiresAt, Instant createdAt) {
		this.groupId = groupId;
		this.inviterUserId = inviterUserId;
		this.tokenHash = tokenHash;
		this.expiresAt = expiresAt;
		this.createdAt = createdAt;
	}

	public void consume(long userId, Instant consumedAt) {
		this.usedBy = userId;
		this.usedAt = consumedAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getUsedAt() {
		return usedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
