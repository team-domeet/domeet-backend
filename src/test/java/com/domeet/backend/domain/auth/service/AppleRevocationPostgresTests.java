package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.oauth.AppleOAuthClient;
import com.domeet.backend.domain.user.service.AccountWithdrawalService;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
		"DOMEET_APPLE_CLIENT_ID=apple-fixture", "DOMEET_APPLE_CLIENT_SECRET=apple-fixture-secret",
		"DOMEET_APPLE_TOKEN_ENCRYPTION_KEY=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
		"DOMEET_ACCESS_TOKEN_SECRET=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
		"domeet.auth.apple-revocation.initial-delay-ms=3600000",
		"domeet.auth.apple-revocation.cleanup-initial-delay-ms=3600000"
})
class AppleRevocationPostgresTests {
	@Autowired JdbcClient jdbc;
	@Autowired AppleAuthorizationService authorizations;
	@Autowired AppleCredentialCipher cipher;
	@Autowired AppleRevocationService worker;
	@Autowired AccountWithdrawalService withdrawal;
	@Autowired LoginSessionService sessions;
	@Autowired TransactionTemplate transactions;
	@Autowired DatabaseClock clock;
	@Autowired SignupExpirationService signupExpiration;
	@MockitoSpyBean AppleOAuthClient apple;

	@Test
	void queuesExpiredSignupAndUnlinkedCredentialsButPreservesCurrentOnes() {
		String expiredSubject = UUID.randomUUID().toString();
		String unlinkedSubject = UUID.randomUUID().toString();
		String currentSubject = UUID.randomUUID().toString();
		String expiredKey = cipher.subjectKey(expiredSubject);
		String unlinkedKey = cipher.subjectKey(unlinkedSubject);
		String currentKey = cipher.subjectKey(currentSubject);
		long user = jdbc.sql("INSERT INTO users (status) VALUES ('PENDING') RETURNING id").query(Long.class).single();
		try {
			jdbc.sql("INSERT INTO social_accounts(user_id,provider,provider_user_id) VALUES (:user,'APPLE',:subject)")
					.param("user", user).param("subject", expiredSubject).update();
			jdbc.sql("""
					INSERT INTO signup_progress (user_id,step,draft_data,updated_at,expires_at)
					VALUES (:user,'IDENTITY_VERIFICATION','{}',statement_timestamp()-interval '31 days',statement_timestamp()-interval '1 day')
					""").param("user", user).update();
			var startedAt = authorizations.beginLogin();
			transactions.executeWithoutResult(status -> {
				authorizations.store(expiredSubject, "expired-token", startedAt);
				authorizations.store(unlinkedSubject, "unlinked-token", startedAt);
				authorizations.store(currentSubject, "current-token", startedAt);
			});
			jdbc.sql("UPDATE apple_authorizations SET updated_at=statement_timestamp()-interval '31 days' WHERE subject_key=:key")
					.param("key", unlinkedKey).update();
			signupExpiration.removeExpiredSignups();
			worker.cleanupExpired();
			assertEquals(0, jdbc.sql("SELECT count(*) FROM users WHERE id=:user").param("user", user).query(Integer.class).single());
			assertEquals(2, jdbc.sql("""
					SELECT count(*) FROM apple_authorizations WHERE subject_key IN (:expired,:unlinked) AND revoke_requested_at IS NOT NULL
					""").param("expired", expiredKey).param("unlinked", unlinkedKey).query(Integer.class).single());
			assertTrue(jdbc.sql("SELECT revoke_requested_at IS NULL FROM apple_authorizations WHERE subject_key=:key")
					.param("key", currentKey).query(Boolean.class).single());
		} finally {
			jdbc.sql("DELETE FROM apple_authorizations WHERE subject_key IN (:expired,:unlinked,:current)")
					.param("expired", expiredKey).param("unlinked", unlinkedKey).param("current", currentKey).update();
			jdbc.sql("DELETE FROM signup_progress WHERE user_id=:user").param("user", user).update();
			jdbc.sql("DELETE FROM social_accounts WHERE user_id=:user").param("user", user).update();
			jdbc.sql("DELETE FROM users WHERE id=:user").param("user", user).update();
		}
	}

	@Test
	void withdrawalQueuesEncryptedCredentialAndRetriesUntilRevoked() throws Exception {
		String subject = UUID.randomUUID().toString();
		String key = cipher.subjectKey(subject);
		String refreshToken = "fixture-apple-refresh-token";
		long user = jdbc.sql("INSERT INTO users (status) VALUES ('ACTIVE') RETURNING id").query(Long.class).single();
		try {
			jdbc.sql("INSERT INTO social_accounts(user_id,provider,provider_user_id) VALUES (:user,'APPLE',:subject)")
					.param("user", user).param("subject", subject).update();
			var loginStartedAt = authorizations.beginLogin();
			transactions.executeWithoutResult(status -> authorizations.store(subject, refreshToken, loginStartedAt));
			byte[] encrypted = jdbc.sql("SELECT encrypted_token FROM apple_authorizations WHERE subject_key=:key")
					.param("key", key).query(byte[].class).single();
			assertFalse(java.util.Arrays.equals(refreshToken.getBytes(StandardCharsets.UTF_8), encrypted));
			assertEquals(refreshToken, cipher.decrypt(key, encrypted));
			assertThrows(java.security.GeneralSecurityException.class, () -> cipher.decrypt(cipher.subjectKey("another"), encrypted));
			withdrawal.withdraw("Bearer " + sessions.issue(user).accessToken());
			assertEquals("WITHDRAWN", jdbc.sql("SELECT status FROM users WHERE id=:id").param("id", user).query(String.class).single());
			assertEquals(0, jdbc.sql("SELECT count(*) FROM social_accounts WHERE user_id=:id").param("id", user).query(Integer.class).single());
			assertTrue(jdbc.sql("SELECT revoke_requested_at IS NOT NULL FROM apple_authorizations WHERE subject_key=:key")
					.param("key", key).query(Boolean.class).single());
			verify(apple, never()).revoke(anyString());
			assertThrows(CustomException.class, () -> transactions.executeWithoutResult(status ->
					authorizations.store(subject, "new-token", loginStartedAt)));
			doThrow(new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE)).doNothing().when(apple).revoke(refreshToken);
			assertTrue(worker.revokeOne());
			assertTrue(jdbc.sql("SELECT encrypted_token IS NOT NULL AND available_at > statement_timestamp() FROM apple_authorizations WHERE subject_key=:key")
					.param("key", key).query(Boolean.class).single());
			jdbc.sql("UPDATE apple_authorizations SET available_at=statement_timestamp() WHERE subject_key=:key").param("key", key).update();
			assertTrue(worker.revokeOne());
			verify(apple, times(2)).revoke(refreshToken);
			assertTrue(jdbc.sql("SELECT encrypted_token IS NULL AND revoked_at IS NOT NULL FROM apple_authorizations WHERE subject_key=:key")
					.param("key", key).query(Boolean.class).single());
			assertThrows(CustomException.class, () -> transactions.executeWithoutResult(status ->
					authorizations.store(subject, "late-token", loginStartedAt)));
			var newLoginStartedAt = authorizations.beginLogin();
			transactions.executeWithoutResult(status -> authorizations.store(subject, "new-token", newLoginStartedAt));
			assertTrue(jdbc.sql("SELECT encrypted_token IS NOT NULL AND revoked_at IS NULL FROM apple_authorizations WHERE subject_key=:key")
					.param("key", key).query(Boolean.class).single());
		} finally {
			jdbc.sql("DELETE FROM apple_authorizations WHERE subject_key=:key").param("key", key).update();
			jdbc.sql("DELETE FROM user_sessions WHERE user_id=:id").param("id", user).update();
			jdbc.sql("DELETE FROM social_accounts WHERE user_id=:id").param("id", user).update();
			jdbc.sql("DELETE FROM users WHERE id=:id").param("id", user).update();
		}
	}
}
