package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.SocialAccount;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.user.enums.UserStatus;
import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {
	boolean existsByUserIdAndProvider(long userId, SocialProvider provider);

	@Query("select a.provider from SocialAccount a where a.userId = :userId order by a.provider")
	List<SocialProvider> findProviders(long userId);

	@Query("select a.providerUserId from SocialAccount a where a.userId = :userId and a.provider = :provider")
	Optional<String> findSubject(long userId, SocialProvider provider);

	@Query("""
			select new com.domeet.backend.domain.auth.repository.SocialAccountRepository$LinkedUser(u.id, u.status)
			from SocialAccount a join User u on u.id = a.userId
			where a.provider = :provider and a.providerUserId = :subject
			""")
	Optional<LinkedUser> findLinkedUser(SocialProvider provider, String subject);

	record LinkedUser(long id, UserStatus status) {
	}
}
