package com.domeet.backend.domain.discover.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "favorite_groups")
@IdClass(FavoriteGroup.Key.class)
public class FavoriteGroup {

	@Id
	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Id
	@Column(name = "group_id", nullable = false)
	private Long groupId;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private Instant createdAt;

	protected FavoriteGroup() {
	}

	public FavoriteGroup(long userId, long groupId) {
		this.userId = userId;
		this.groupId = groupId;
	}

	public static class Key implements Serializable {
		private Long userId;
		private Long groupId;

		public Key() {
		}

		public Key(Long userId, Long groupId) {
			this.userId = userId;
			this.groupId = groupId;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) return true;
			if (!(other instanceof Key that)) return false;
			return Objects.equals(userId, that.userId) && Objects.equals(groupId, that.groupId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(userId, groupId);
		}
	}
}
