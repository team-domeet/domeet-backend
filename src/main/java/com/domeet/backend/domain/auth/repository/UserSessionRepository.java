package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.UserSession;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {
}
