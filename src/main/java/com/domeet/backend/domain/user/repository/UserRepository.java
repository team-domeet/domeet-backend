package com.domeet.backend.domain.user.repository;

import com.domeet.backend.domain.user.entity.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :id")
	Optional<User> lockById(long id);

	@Query(value = "SELECT id FROM users WHERE id = :id AND status = 'ACTIVE' FOR UPDATE NOWAIT", nativeQuery = true)
	Optional<Long> lockActiveSuccessionCandidate(long id);

	boolean existsByIdAndVerifiedAt(long id, Instant verifiedAt);
	boolean existsByVerifiedIdentityKeyAndIdNot(String key, long id);

	@Modifying
	@Query(value = """
			UPDATE users u SET verified_identity_key = NULL, birth_year = NULL,
			  verified_at = NULL, updated_at = statement_timestamp()
			WHERE u.status = 'PENDING' AND u.verified_identity_key = :key
			  AND EXISTS (SELECT 1 FROM signup_progress p WHERE p.user_id = u.id
			              AND p.expires_at <= statement_timestamp())
			""", nativeQuery = true)
	int releaseExpiredSignupIdentity(String key);

}
