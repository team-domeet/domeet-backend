package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.entity.GroupInvitation;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface GroupInvitationRepository extends JpaRepository<GroupInvitation, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from GroupInvitation i where i.tokenHash = :tokenHash")
	Optional<GroupInvitation> lockByTokenHash(String tokenHash);
}
