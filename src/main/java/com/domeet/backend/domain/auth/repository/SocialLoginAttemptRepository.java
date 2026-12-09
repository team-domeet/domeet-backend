package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.SocialLoginAttempt;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface SocialLoginAttemptRepository extends JpaRepository<SocialLoginAttempt, UUID> {
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from SocialLoginAttempt a where a.id = :id")
	Optional<SocialLoginAttempt> lockById(UUID id);
}
