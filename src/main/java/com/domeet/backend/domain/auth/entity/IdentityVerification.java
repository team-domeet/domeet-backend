package com.domeet.backend.domain.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "signup_identity_verification_attempts")
public class IdentityVerification {

	@Id
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(name = "confirmed_at")
	private Instant confirmedAt;

	@Column(name = "birth_date_available")
	private Boolean birthDateAvailable;

	@Column(name = "ci_available")
	private Boolean ciAvailable;

	protected IdentityVerification() {
	}

	public static IdentityVerification start(long userId, Instant tokenExpiry, Instant now) {
		IdentityVerification verification = new IdentityVerification();
		verification.id = UUID.randomUUID();
		verification.userId = userId;
		verification.createdAt = now;
		Instant limit = now.plus(Duration.ofMinutes(15));
		verification.expiresAt = tokenExpiry.isBefore(limit) ? tokenExpiry : limit;
		return verification;
	}

	public UUID getId() {
		return id;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public boolean isExpired(Instant now) {
		return !expiresAt.isAfter(now);
	}

	public Long getUserId() {
		return userId;
	}

	public Instant getConfirmedAt() {
		return confirmedAt;
	}

	public boolean isConfirmed() {
		return confirmedAt != null;
	}

	public boolean isBirthDateAvailable() {
		return Boolean.TRUE.equals(birthDateAvailable);
	}

	public boolean isCiAvailable() {
		return Boolean.TRUE.equals(ciAvailable);
	}
}
