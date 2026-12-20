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
	@Enumerated(EnumType.STRING)
	private Purpose purpose;
	private UUID sessionId;
	private byte[] nonceHash;
	private Instant createdAt;
	private Instant expiresAt;
	private Instant usedAt;

	protected SocialLoginAttempt() {
	}

	public SocialLoginAttempt(UUID id, SocialProvider provider, byte[] nonceHash, Instant createdAt, Instant expiresAt) {
		this(id, provider, nonceHash, createdAt, expiresAt, Purpose.LOGIN, null);
	}

	public SocialLoginAttempt(UUID id, SocialProvider provider, byte[] nonceHash, Instant createdAt, Instant expiresAt,
			Purpose purpose, UUID sessionId) {
		this.id = id;
		this.purpose = purpose;
		this.sessionId = sessionId;
		this.provider = provider;
		this.nonceHash = nonceHash.clone();
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	public boolean consume(SocialProvider provider, byte[] nonceHash, Instant now) {
		return consume(provider, nonceHash, now, Purpose.LOGIN, null);
	}

	public boolean consume(SocialProvider provider, byte[] nonceHash, Instant now, Purpose purpose, UUID sessionId) {
		if (this.purpose != purpose || !java.util.Objects.equals(this.sessionId, sessionId)
				|| this.provider != provider || usedAt != null || !expiresAt.isAfter(now)
				|| !java.security.MessageDigest.isEqual(this.nonceHash, nonceHash)) {
			return false;
		}
		usedAt = now;
		return true;
	}

	public enum Purpose {
		LOGIN, LINK_REAUTH, LINK_TARGET
	}
}
