package com.domeet.backend.domain.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "user_blocks")
@IdClass(UserBlock.Key.class)
public class UserBlock {

	@Id
	@Column(name = "blocker_user_id", nullable = false)
	private Long blockerUserId;

	@Id
	@Column(name = "blocked_user_id", nullable = false)
	private Long blockedUserId;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private Instant createdAt;

	protected UserBlock() {
	}

	public UserBlock(long blockerUserId, long blockedUserId) {
		this.blockerUserId = blockerUserId;
		this.blockedUserId = blockedUserId;
	}

	public static class Key implements Serializable {
		private Long blockerUserId;
		private Long blockedUserId;

		public Key() {
		}

		public Key(Long blockerUserId, Long blockedUserId) {
			this.blockerUserId = blockerUserId;
			this.blockedUserId = blockedUserId;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) return true;
			if (!(other instanceof Key that)) return false;
			return Objects.equals(blockerUserId, that.blockerUserId) && Objects.equals(blockedUserId, that.blockedUserId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(blockerUserId, blockedUserId);
		}
	}
}
