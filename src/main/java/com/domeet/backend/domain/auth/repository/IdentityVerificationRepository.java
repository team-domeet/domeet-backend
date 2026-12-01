package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.IdentityVerification;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface IdentityVerificationRepository extends JpaRepository<IdentityVerification, UUID> {

	@Query("""
			select v from IdentityVerification v
			where v.id = :id and v.userId in (
			    select p.userId from SignupProgress p, SocialAccount a, User u
			    where a.userId = u.id and p.userId = u.id
			      and a.provider = :provider
			      and a.providerUserId = :subject
			      and u.status = com.domeet.backend.domain.user.enums.UserStatus.PENDING
			      and p.expiresAt > :now
			      and (p.step = com.domeet.backend.domain.auth.enums.SignupStep.IDENTITY_VERIFICATION
			           or (p.step = com.domeet.backend.domain.auth.enums.SignupStep.PROFILE and v.confirmedAt = u.verifiedAt))
			)
			""")
	Optional<IdentityVerification> findOwnedAttempt(UUID id, SocialProvider provider, String subject, Instant now);

	@Query("select v.confirmedAt from IdentityVerification v where v.id = :id")
	Instant confirmedAt(UUID id);

	// 포트원 조회 이후에도 만료와 소유권을 DB 시각 기준으로 확인한다.
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE signup_identity_verification_attempts
			SET confirmed_at = statement_timestamp(), birth_date_available = :birthDate, ci_available = :ci
			WHERE id = :id AND confirmed_at IS NULL AND expires_at > statement_timestamp()
			  AND user_id IN (
			      SELECT p.user_id FROM signup_progress p
			      JOIN users u ON u.id = p.user_id
			      JOIN social_accounts a ON a.user_id = u.id
			      WHERE a.provider = :provider AND a.provider_user_id = :subject
			        AND u.status = 'PENDING' AND p.step = 'IDENTITY_VERIFICATION'
			        AND p.expires_at > statement_timestamp()
			  )
			""", nativeQuery = true)
	int confirmIfActive(UUID id, String provider, String subject, boolean birthDate, boolean ci);
}
