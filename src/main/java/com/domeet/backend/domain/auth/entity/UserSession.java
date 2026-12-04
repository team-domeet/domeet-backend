package com.domeet.backend.domain.auth.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_sessions")
public class UserSession {

	@Id
	private UUID id;
	private Long userId;
	private String refreshTokenHash;
	private Instant expiresAt;
	private Instant lastActiveAt;
	private Instant revokedAt;
	private Instant createdAt;

	public UUID getId() {
		return id;
	}

	public boolean isActive(Instant now) {
		return revokedAt == null && !isExpired(now);
	}

	public boolean isExpired(Instant now) {
		return !expiresAt.isAfter(now);
	}

	public void revoke(Instant now) {
		if (revokedAt == null) {
			revokedAt = now;
		}
	}

	public void rotateRefreshToken(String newHash, Instant now, Instant newExpiry) {
		refreshTokenHash = newHash;
		lastActiveAt = now;
		expiresAt = newExpiry;
	}

	protected UserSession() {
	}

	public UserSession(UUID id, long userId, String refreshTokenHash, Instant now, Instant expiresAt) {
		this.id = id;
		this.userId = userId;
		this.refreshTokenHash = refreshTokenHash;
		this.expiresAt = expiresAt;
		this.lastActiveAt = now;
		this.createdAt = now;
	}
}
