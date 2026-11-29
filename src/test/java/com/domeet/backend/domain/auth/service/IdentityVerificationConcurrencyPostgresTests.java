package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.TestChannel;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedGoogleToken;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@SpringBootTest
class IdentityVerificationConcurrencyPostgresTests {

	@Autowired
	private IdentityVerificationService service;

	@Autowired
	private JdbcClient jdbc;

	@MockitoBean
	private PortOneClient portOne;

	private long userId;
	private VerifiedGoogleToken token;

	@BeforeEach
	void createSignup() {
		String subject = UUID.randomUUID().toString();
		userId = jdbc.sql("INSERT INTO users (status) VALUES ('PENDING') RETURNING id").query(Long.class).single();
		jdbc.sql("INSERT INTO social_accounts (user_id, provider, provider_user_id) VALUES (:id, 'GOOGLE', :subject)")
				.param("id", userId).param("subject", subject).update();
		jdbc.sql("""
				INSERT INTO signup_progress (user_id, step, draft_data, updated_at, expires_at)
				VALUES (:id, 'IDENTITY_VERIFICATION', '{}', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days')
				""").param("id", userId).update();
		token = new VerifiedGoogleToken(subject, Instant.now().plusSeconds(3600));
		when(portOne.testChannel()).thenReturn(Optional.of(new TestChannel("store", "channel")));
	}

	@AfterEach
	void removeSignup() {
		jdbc.sql("DELETE FROM signup_progress WHERE user_id = :id").param("id", userId).update();
		jdbc.sql("DELETE FROM social_accounts WHERE user_id = :id").param("id", userId).update();
		jdbc.sql("DELETE FROM users WHERE id = :id").param("id", userId).update();
	}

	@Test
	void concurrentConfirmationsReuseTheFirstSavedResult() throws Exception {
		UUID id = service.start(token).identityVerificationId();
		var queried = new CyclicBarrier(2);
		when(portOne.findVerifiedFields(id)).thenAnswer(invocation -> {
			assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
			int index = queried.await(5, TimeUnit.SECONDS);
			return Optional.of(new VerifiedFields(index == 0, index != 0));
		});
		Callable<IdentityVerificationConfirm> confirm = () -> service.confirm(token, id);
		try (var threads = Executors.newFixedThreadPool(2)) {
			var first = threads.submit(confirm);
			var second = threads.submit(confirm);
			IdentityVerificationConfirm result = first.get(10, TimeUnit.SECONDS);
			assertEquals(result, second.get(10, TimeUnit.SECONDS));
			var stored = jdbc.sql("""
					SELECT birth_date_available, ci_available FROM signup_identity_verification_attempts WHERE id = :id
					""").param("id", id).query().singleRow();
			assertEquals(result.birthDateAvailable(), stored.get("birth_date_available"));
			assertEquals(result.ciAvailable(), stored.get("ci_available"));
		}
	}

	@Test
	void expirationDuringPortOneCallPreventsConfirmation() {
		UUID id = service.start(token).identityVerificationId();
		when(portOne.findVerifiedFields(id)).thenAnswer(invocation -> {
			assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
			jdbc.sql("""
					UPDATE signup_identity_verification_attempts
					SET created_at = statement_timestamp() - INTERVAL '2 minutes',
					    expires_at = statement_timestamp() - INTERVAL '1 minute' WHERE id = :id
					""").param("id", id).update();
			return Optional.of(new VerifiedFields(true, true));
		});
		assertEquals(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_EXPIRED,
				assertThrows(CustomException.class, () -> service.confirm(token, id)).getErrorCode());
		assertUnconfirmed(id);
	}

	@Test
	void changedUserStatusDuringPortOneCallPreventsConfirmation() {
		UUID id = service.start(token).identityVerificationId();
		when(portOne.findVerifiedFields(id)).thenAnswer(invocation -> {
			jdbc.sql("UPDATE users SET status = 'ACTIVE' WHERE id = :id").param("id", userId).update();
			return Optional.of(new VerifiedFields(true, true));
		});
		assertEquals(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND,
				assertThrows(CustomException.class, () -> service.confirm(token, id)).getErrorCode());
		assertUnconfirmed(id);
	}

	@Test
	void changedSignupStepDuringPortOneCallPreventsConfirmation() {
		UUID id = service.start(token).identityVerificationId();
		when(portOne.findVerifiedFields(id)).thenAnswer(invocation -> {
			jdbc.sql("UPDATE signup_progress SET step = 'PROFILE' WHERE user_id = :id").param("id", userId).update();
			return Optional.of(new VerifiedFields(true, true));
		});
		assertEquals(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND,
				assertThrows(CustomException.class, () -> service.confirm(token, id)).getErrorCode());
		assertUnconfirmed(id);
	}

	@Test
	void attemptLifetimeNeverExceedsFifteenMinutes() {
		UUID id = service.start(token).identityVerificationId();
		assertEquals(900, jdbc.sql("""
				SELECT EXTRACT(EPOCH FROM expires_at - created_at)::int
				FROM signup_identity_verification_attempts WHERE id = :id
				""").param("id", id).query(Integer.class).single());
	}

	private void assertUnconfirmed(UUID id) {
		assertEquals(0, jdbc.sql("""
				SELECT count(*) FROM signup_identity_verification_attempts WHERE id = :id AND confirmed_at IS NOT NULL
				""").param("id", id).query(Integer.class).single());
	}
}
