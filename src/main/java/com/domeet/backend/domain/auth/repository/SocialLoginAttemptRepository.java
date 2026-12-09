package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.SocialLoginAttempt;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SocialLoginAttemptRepository extends JpaRepository<SocialLoginAttempt, UUID> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from SocialLoginAttempt a where a.id = :id")
	Optional<SocialLoginAttempt> lockById(UUID id);

	// Skip rows another instance or a login completion currently holds.
	@Modifying(flushAutomatically = true)
	@Query(value = """
			DELETE FROM social_login_attempts
			WHERE id IN (
				SELECT id FROM social_login_attempts
				WHERE expires_at <= :now
				ORDER BY expires_at, id
				LIMIT :batchSize
				FOR UPDATE SKIP LOCKED
			)
			""", nativeQuery = true)
	int deleteExpiredBatch(Instant now, int batchSize);
}
