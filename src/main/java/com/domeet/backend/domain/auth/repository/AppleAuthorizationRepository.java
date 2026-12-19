package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.AppleAuthorization;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AppleAuthorizationRepository extends Repository<AppleAuthorization, String> {
	@Modifying
	@Query(value = """
			INSERT INTO apple_authorizations (subject_key, encrypted_token, updated_at)
			VALUES (:subjectKey, :encryptedToken, :now)
			ON CONFLICT (subject_key) DO UPDATE SET encrypted_token = EXCLUDED.encrypted_token,
			    updated_at = EXCLUDED.updated_at, revoked_at = NULL
			WHERE apple_authorizations.revoke_requested_at IS NULL
			  AND (apple_authorizations.revoked_at IS NULL OR apple_authorizations.revoked_at < :loginStartedAt)
			""", nativeQuery = true)
	int saveVerified(String subjectKey, byte[] encryptedToken, Instant now, Instant loginStartedAt);

	@Query(value = """
			SELECT subject_key FROM apple_authorizations WHERE subject_key = :subjectKey
			  AND revoke_requested_at IS NULL AND revoked_at IS NULL FOR UPDATE
			""", nativeQuery = true)
	Optional<String> lockUsable(String subjectKey);

	@Modifying
	@Query(value = """
			UPDATE apple_authorizations SET revoke_requested_at = :now, available_at = :now
			WHERE subject_key IN (SELECT encode(sha256(convert_to(provider_user_id, 'UTF8')), 'hex')
			    FROM social_accounts WHERE user_id = :userId AND provider = 'APPLE')
			  AND encrypted_token IS NOT NULL AND revoke_requested_at IS NULL
			""", nativeQuery = true)
	void requestForUser(long userId, Instant now);

	@Modifying
	@Query(value = """
			UPDATE apple_authorizations SET revoke_requested_at = :now, available_at = :now
			WHERE subject_key IN (SELECT credential.subject_key FROM apple_authorizations credential
			    WHERE credential.revoked_at IS NULL AND credential.revoke_requested_at IS NULL AND credential.updated_at <= :cutoff
			      AND NOT EXISTS (SELECT 1 FROM social_accounts account WHERE account.provider = 'APPLE'
			          AND encode(sha256(convert_to(account.provider_user_id, 'UTF8')), 'hex') = credential.subject_key)
			    ORDER BY credential.updated_at LIMIT 100 FOR UPDATE SKIP LOCKED)
			""", nativeQuery = true)
	void requestExpiredUnlinked(Instant cutoff, Instant now);

	@Query(value = """
			WITH candidate AS (SELECT subject_key FROM apple_authorizations
			    WHERE revoke_requested_at IS NOT NULL AND available_at <= :now
			    ORDER BY available_at, subject_key LIMIT 1 FOR UPDATE SKIP LOCKED)
			UPDATE apple_authorizations credential SET available_at = :leaseUntil, lease_id = :leaseId
			FROM candidate WHERE credential.subject_key = candidate.subject_key
			RETURNING credential.subject_key
			""", nativeQuery = true)
	Optional<String> claim(Instant now, Instant leaseUntil, UUID leaseId);

	@Query(value = """
			SELECT subject_key AS "subjectKey", encrypted_token AS "encryptedToken" FROM apple_authorizations
			WHERE subject_key = :subjectKey AND lease_id = :leaseId AND available_at > :now
			""", nativeQuery = true)
	Optional<Claim> findClaim(String subjectKey, UUID leaseId, Instant now);

	@Modifying
	@Query(value = """
			UPDATE apple_authorizations SET encrypted_token = NULL, revoke_requested_at = NULL,
			    available_at = NULL, lease_id = NULL, revoked_at = :now, updated_at = :now
			WHERE subject_key = :subjectKey AND lease_id = :leaseId AND available_at > :now
			""", nativeQuery = true)
	void complete(String subjectKey, UUID leaseId, Instant now);

	@Modifying
	@Query(value = """
			UPDATE apple_authorizations SET available_at = :retryAt, lease_id = NULL
			WHERE subject_key = :subjectKey AND lease_id = :leaseId AND available_at > :now
			""", nativeQuery = true)
	void retry(String subjectKey, UUID leaseId, Instant now, Instant retryAt);

	@Modifying
	@Query(value = """
			DELETE FROM apple_authorizations WHERE subject_key IN (SELECT subject_key FROM apple_authorizations
			    WHERE revoked_at <= :cutoff ORDER BY revoked_at LIMIT 100 FOR UPDATE SKIP LOCKED)
			""", nativeQuery = true)
	void purgeRevoked(Instant cutoff);

	interface Claim {
		String getSubjectKey();
		byte[] getEncryptedToken();
	}
}
