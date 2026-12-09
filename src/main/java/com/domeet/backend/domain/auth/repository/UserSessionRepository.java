package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.UserSession;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

	@Query("select s.userId from UserSession s where s.refreshTokenHash = :hash")
	Optional<Long> findOwnerByRefreshTokenHash(String hash);

	@Query("""
			select count(s) > 0
			from UserSession s, User u
			where s.id = :id and s.userId = :userId and u.id = s.userId
			  and u.status = com.domeet.backend.domain.user.enums.UserStatus.ACTIVE
			  and s.revokedAt is null and s.expiresAt > :now
			""")
	boolean existsActiveSession(UUID id, long userId, Instant now);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<UserSession> findByIdAndUserId(UUID id, long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from UserSession s where s.refreshTokenHash = :hash")
	Optional<UserSession> lockByRefreshTokenHash(String hash);

	@Modifying(flushAutomatically = true)
	@Query("update UserSession s set s.revokedAt = :now where s.userId = :userId and s.revokedAt is null")
	int revokeAllForUser(long userId, Instant now);
}
