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

	protected SocialLoginAttempt() {
	}

	public SocialLoginAttempt(UUID id, SocialProvider provider, byte[] nonceHash, Instant createdAt, Instant expiresAt) {
		this.id = id;
		this.provider = provider;
		this.nonceHash = nonceHash.clone();
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}
}
