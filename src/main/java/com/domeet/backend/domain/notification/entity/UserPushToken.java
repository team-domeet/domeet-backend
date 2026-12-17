package com.domeet.backend.domain.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_push_tokens")
public class UserPushToken {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private long userId;

	@Column(nullable = false)
	private UUID sessionId;

	@Column(nullable = false, length = 500)
	private String pushToken;

	@Column(nullable = false, length = 10)
	private String platform;

	@Column(name = "is_active", nullable = false)
	private boolean active;

	@Column(nullable = false)
	private Instant lastRegisteredAt;

	@Column(nullable = false)
	private Instant createdAt;

	protected UserPushToken() {
	}
}
