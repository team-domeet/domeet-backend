package com.domeet.backend.domain.auth.entity;

import com.domeet.backend.domain.auth.enums.SignupStep;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "signup_progress")
public class SignupProgress {

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private SignupStep step;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "draft_data", nullable = false, columnDefinition = "jsonb")
	private Map<String, Object> draftData;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	protected SignupProgress() {
	}

	public static SignupProgress beginIdentityVerification(long userId, Map<String, String> versions, Instant now) {
		SignupProgress progress = new SignupProgress();
		progress.userId = userId;
		progress.step = SignupStep.IDENTITY_VERIFICATION;
		progress.draftData = Map.of("terms", Map.copyOf(versions), "termsAcceptedAt", now.toString());
		progress.updatedAt = now;
		progress.expiresAt = now.plus(Duration.ofDays(30));
		return progress;
	}

	public Long getUserId() {
		return userId;
	}

	public SignupStep getStep() {
		return step;
	}

	public boolean isExpired(Instant now) {
		return !expiresAt.isAfter(now);
	}

	public boolean canVerifyIdentity(Instant now) {
		return step == SignupStep.IDENTITY_VERIFICATION && !isExpired(now);
	}

	public void advanceToProfile(Instant now) {
		step = SignupStep.PROFILE;
		updatedAt = now;
		expiresAt = now.plus(Duration.ofDays(30));
	}

	public void saveProfile(Map<String, String> profile, Instant now) {
		draftData = new HashMap<>(draftData);
		draftData.put("profile", Map.copyOf(profile));
		step = SignupStep.INTERESTS;
		updatedAt = now;
		expiresAt = now.plus(Duration.ofDays(30));
	}

	public String profileField(String field) {
		if (draftData.get("profile") instanceof Map<?, ?> profile) {
			return (String) profile.get(field);
		}
		return null;
	}

	public void complete(Instant now) {
		draftData = new HashMap<>(draftData);
		draftData.remove("profile");
		step = SignupStep.COMPLETED;
		updatedAt = now;
	}

	public boolean hasRecordedConsent(Map<String, String> versions, Instant now) {
		return !isExpired(now) && step != SignupStep.COMPLETED
				&& draftData.get("terms") instanceof Map<?, ?> terms
				&& versions.entrySet().stream().allMatch(entry -> entry.getValue().equals(terms.get(entry.getKey())));
	}
	public void renewConsent(Map<String, String> versions, Instant now) {
		draftData = new HashMap<>(draftData);
		draftData.put("terms", Map.copyOf(versions));
		draftData.put("termsAcceptedAt", now.toString());
		updatedAt = now;
	}
}
