package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.user.enums.UserStatus;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SocialAccountRepository {

	private final JdbcClient jdbcClient;

	public SocialAccountRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	public Optional<LinkedUser> findLinkedUser(String provider, String providerUserId) {
		return jdbcClient.sql("""
				SELECT u.id, u.status
				FROM social_accounts AS sa
				JOIN users AS u ON u.id = sa.user_id
				WHERE sa.provider = :provider AND sa.provider_user_id = :providerUserId
				""")
				.param("provider", provider)
				.param("providerUserId", providerUserId)
				.query((row, rowNumber) -> new LinkedUser(
						row.getLong("id"), UserStatus.valueOf(row.getString("status"))))
				.optional();
	}

	public void linkGoogle(long userId, String subject) {
		jdbcClient.sql("""
				INSERT INTO social_accounts (user_id, provider, provider_user_id)
				VALUES (:userId, 'GOOGLE', :subject)
				""")
				.param("userId", userId)
				.param("subject", subject)
				.update();
	}

	public record LinkedUser(long id, UserStatus status) {
	}

}
