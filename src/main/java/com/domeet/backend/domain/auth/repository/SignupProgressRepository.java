package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.SignupProgress;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SignupProgressRepository extends JpaRepository<SignupProgress, Long> {

	// Lock the same account rows as identity confirmation before changing the signup step.
	@Query(value = """
			SELECT p.* FROM signup_progress p
			JOIN users u ON u.id = p.user_id
			JOIN social_accounts a ON a.user_id = u.id
			WHERE a.provider = :provider AND a.provider_user_id = :subject
			FOR UPDATE OF p, u, a
			""", nativeQuery = true)
	Optional<SignupProgress> lockProgress(String provider, String subject);

	// 사용자 행이 생기기 전부터 동일 소셜 계정의 가입 요청을 직렬화한다.
	@Query(value = "SELECT true FROM pg_advisory_xact_lock(hashtextextended(:account, 0))", nativeQuery = true)
	boolean lockAccount(String account);

	// 같은 쓰기 트랜잭션에서 인증 시도를 저장할 때까지 자격 변경을 막는다.
	@Query(value = """
			SELECT p.* FROM signup_progress p
			JOIN users u ON u.id = p.user_id
			JOIN social_accounts a ON a.user_id = u.id
			WHERE a.provider = :provider AND a.provider_user_id = :subject
			  AND u.status = 'PENDING' AND p.step = 'IDENTITY_VERIFICATION'
			  AND p.expires_at > statement_timestamp()
			FOR UPDATE OF p, u, a
			""", nativeQuery = true)
	Optional<SignupProgress> lockEligibleProgress(String provider, String subject);

	@Query(value = """
			SELECT p.user_id FROM signup_progress p JOIN users u ON u.id = p.user_id
			JOIN social_accounts a ON a.id = (SELECT min(sa.id) FROM social_accounts sa WHERE sa.user_id = u.id)
			WHERE u.status = 'PENDING' AND p.step <> 'COMPLETED' AND p.expires_at <= :now
			ORDER BY p.expires_at, p.user_id LIMIT :limit FOR UPDATE OF p, u, a SKIP LOCKED
			""", nativeQuery = true)
	List<Long> lockExpiredPendingUsers(Instant now, int limit);

	@Query(value = """
			SELECT NOT EXISTS (SELECT 1 FROM users WHERE id = :userId)
				OR EXISTS (SELECT 1 FROM signup_progress p JOIN users u ON u.id = p.user_id
					WHERE p.user_id = :userId AND u.status = 'PENDING'
						AND p.step <> 'COMPLETED' AND p.expires_at <= statement_timestamp())
			""", nativeQuery = true)
	boolean canRestart(long userId);

	@Modifying
	@Query(value = "DELETE FROM social_accounts WHERE user_id = :userId", nativeQuery = true)
	void deletePendingSocialAccounts(long userId);

	@Modifying
	@Query(value = "DELETE FROM signup_progress WHERE user_id = :userId", nativeQuery = true)
	void deletePendingProgress(long userId);

	@Modifying
	@Query(value = "DELETE FROM users WHERE id = :userId AND status = 'PENDING'", nativeQuery = true)
	int deletePendingUser(long userId);
}
