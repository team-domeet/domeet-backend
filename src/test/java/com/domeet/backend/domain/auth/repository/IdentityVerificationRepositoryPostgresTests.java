package com.domeet.backend.domain.auth.repository;

import com.domeet.backend.domain.auth.entity.IdentityVerification;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class IdentityVerificationRepositoryPostgresTests {

	@Autowired
	private IdentityVerificationRepository verifications;
	@Autowired
	private SignupProgressRepository progress;
	@Autowired
	private DatabaseClock clock;
	@Autowired
	private JdbcClient jdbc;

	@ParameterizedTest
	@EnumSource(SocialProvider.class)
	void locksAndConfirmsOnlyTheMatchingProviderAccount(SocialProvider provider) {
		String subject = UUID.randomUUID().toString();
		long userId = jdbc.sql("INSERT INTO users (status) VALUES ('PENDING') RETURNING id").query(Long.class).single();
		jdbc.sql("INSERT INTO social_accounts (user_id, provider, provider_user_id) VALUES (:id, :provider, :subject)")
				.param("id", userId).param("provider", provider.name()).param("subject", subject).update();
		jdbc.sql("""
				INSERT INTO signup_progress (user_id, step, draft_data, updated_at, expires_at)
				VALUES (:id, 'IDENTITY_VERIFICATION', '{}', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days')
				""").param("id", userId).update();
		var now = clock.statementTime();
		var signup = progress.lockEligibleProgress(provider.name(), subject).orElseThrow();
		assertTrue(signup.canVerifyIdentity(now));
		assertEquals(userId, signup.getUserId());
		var attempt = verifications.saveAndFlush(IdentityVerification.start(userId, now.plusSeconds(900), now));
		SocialProvider other = provider == SocialProvider.GOOGLE ? SocialProvider.APPLE : SocialProvider.GOOGLE;
		assertTrue(progress.lockEligibleProgress(other.name(), subject).isEmpty());
		assertTrue(verifications.findOwnedAttempt(attempt.getId(), other, subject, now).isEmpty());
		assertEquals(0, verifications.confirmIfActive(attempt.getId(), other.name(), subject, true, false));
		assertEquals(1, verifications.confirmIfActive(attempt.getId(), provider.name(), subject, true, false));
		assertEquals(0, verifications.confirmIfActive(attempt.getId(), provider.name(), subject, false, true));
		var saved = verifications.findOwnedAttempt(attempt.getId(), provider, subject, clock.statementTime()).orElseThrow();
		assertTrue(saved.isConfirmed());
		assertTrue(saved.isBirthDateAvailable());
	}
}
