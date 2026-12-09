package com.domeet.backend.domain.auth.entity;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "social_accounts")
public class SocialAccount {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private SocialProvider provider;

	@Column(name = "provider_user_id", nullable = false, length = 255)
	private String providerUserId;

	@Column(name = "linked_at", nullable = false, updatable = false)
	private Instant linkedAt;

	protected SocialAccount() {
	}

	public static SocialAccount link(long userId, SocialProvider provider, String subject) {
		SocialAccount account = new SocialAccount();
		account.userId = userId;
		account.provider = provider;
		account.providerUserId = subject;
		return account;
	}

	@PrePersist
	private void recordLinkedAt() {
		linkedAt = Instant.now();
	}
}
