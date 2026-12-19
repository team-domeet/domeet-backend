package com.domeet.backend.domain.auth.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "apple_authorizations")
public class AppleAuthorization {
	@Id
	private String subjectKey;
	private byte[] encryptedToken;
	private Instant updatedAt;
	private Instant revokeRequestedAt;
	private Instant availableAt;
	private UUID leaseId;
	private Instant revokedAt;

	protected AppleAuthorization() {
	}
}
