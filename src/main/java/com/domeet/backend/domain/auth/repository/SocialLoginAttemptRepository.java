package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.SocialLoginAttempt;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SocialLoginAttemptRepository extends JpaRepository<SocialLoginAttempt, UUID> {
}
