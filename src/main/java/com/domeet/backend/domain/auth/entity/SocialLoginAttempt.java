package com.domeet.backend.domain.auth.entity;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "social_login_attempts")
public class SocialLoginAttempt {
	@Id
	private UUID id;
	@Enumerated(EnumType.STRING)
	private SocialProvider provider;
	private byte[] nonceHash;
	private Instant createdAt;
	private Instant expiresAt;
	private Instant usedAt;

	protected SocialLoginAttempt() {
	}

	public SocialLoginAttempt(UUID id, SocialProvider provider, byte[] nonceHash, Instant createdAt, Instant expiresAt) {
		this.id = id;
		this.provider = provider;
		this.nonceHash = nonceHash.clone();
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	public boolean consume(SocialProvider provider, byte[] nonceHash, Instant now) {
		if (this.provider != provider || usedAt != null || !expiresAt.isAfter(now)
				|| !java.security.MessageDigest.isEqual(this.nonceHash, nonceHash)) {
			return false;
		}
		usedAt = now;
		return true;
	}
}
