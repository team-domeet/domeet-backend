package com.domeet.backend.domain.group.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "user_group_contexts")
public class UserGroupContext {

	@Id
	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "group_id", nullable = false)
	private Long groupId;

	@Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
	private Instant updatedAt;

	protected UserGroupContext() {
	}

	public Long getGroupId() {
		return groupId;
	}
}
