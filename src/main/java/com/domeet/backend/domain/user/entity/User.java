package com.domeet.backend.domain.user.entity;

import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private UserStatus status;

	@Column(name = "birth_year")
	private Short birthYear;

	@Column(name = "verified_identity_key", length = 255)
	private String verifiedIdentityKey;

	@Column(name = "verified_at")
	private Instant verifiedAt;

	@Column(name = "profile_photo_cleanup_pending", nullable = false)
	private boolean profilePhotoCleanupPending;
	@Column(name = "push_enabled", nullable = false)
	private boolean pushEnabled = true;

	protected User() {
	}

	public static User createPending() {
		User user = new User();
		user.status = UserStatus.PENDING;
		return user;
	}

	public void recordSignupIdentity(short year, String identityKey, Instant confirmedAt) {
		birthYear = year;
		verifiedIdentityKey = identityKey;
		verifiedAt = confirmedAt;
	}

	public void activate() {
		status = UserStatus.ACTIVE;
	}

	public void withdraw() {
		status = UserStatus.WITHDRAWN;
		birthYear = null;
		verifiedIdentityKey = null;
		verifiedAt = null;
		profilePhotoCleanupPending = true;
		pushEnabled = true;
	}

	public void completeProfilePhotoCleanup() {
		profilePhotoCleanupPending = false;
	}

	public Long getId() {
		return id;
	}

	public boolean isPushEnabled() {
		return pushEnabled;
	}

	public void changePushEnabled(boolean enabled) {
		pushEnabled = enabled;
	}

	public UserStatus getStatus() {
		return status;
	}

	public Short getBirthYear() {
		return birthYear;
	}

	public String getVerifiedIdentityKey() {
		return verifiedIdentityKey;
	}

	public Instant getVerifiedAt() {
		return verifiedAt;
	}
}
