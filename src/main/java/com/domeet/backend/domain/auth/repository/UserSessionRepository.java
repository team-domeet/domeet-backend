package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.UserSession;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

	@Query("select s.userId from UserSession s where s.refreshTokenHash = :hash")
	Optional<Long> findOwnerByRefreshTokenHash(String hash);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from UserSession s where s.refreshTokenHash = :hash")
	Optional<UserSession> lockByRefreshTokenHash(String hash);
}
