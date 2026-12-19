package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerificationChannel;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedSignupToken;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "DOMEET_IDENTITY_HMAC_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class IdentityVerificationConcurrencyPostgresTests {

	@Autowired
	private IdentityVerificationService service;

	@Autowired
	private JdbcClient jdbc;

	@MockitoBean
	private PortOneClient portOne;

	private long userId;
	private long additionalUserId;
	private VerifiedSignupToken token;

	@BeforeEach
	void createSignup() {
		token = createSignupForSubject(UUID.randomUUID().toString());
	}

	private VerifiedSignupToken createSignupForSubject(String subject) {
		long id = jdbc.sql("INSERT INTO users (status) VALUES ('PENDING') RETURNING id").query(Long.class).single();
		jdbc.sql("INSERT INTO social_accounts (user_id, provider, provider_user_id) VALUES (:id, 'GOOGLE', :subject)")
				.param("id", id).param("subject", subject).update();
		jdbc.sql("""
				INSERT INTO signup_progress (user_id, step, draft_data, updated_at, expires_at)
				VALUES (:id, 'IDENTITY_VERIFICATION', '{}', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days')
				""").param("id", id).update();
		if (userId == 0) {
			userId = id;
		} else {
			additionalUserId = id;
		}
		when(portOne.verificationChannel()).thenReturn(Optional.of(new VerificationChannel("store", "channel")));
		return new VerifiedSignupToken(SocialProvider.GOOGLE, subject, Instant.now().plusSeconds(3600));
	}

	@AfterEach
	void removeSignup() {
		removeSignup(userId);
		if (additionalUserId != 0) {
			removeSignup(additionalUserId);
		}
	}

	private void removeSignup(long id) {
		jdbc.sql("DELETE FROM signup_progress WHERE user_id = :id").param("id", id).update();
		jdbc.sql("DELETE FROM social_accounts WHERE user_id = :id").param("id", id).update();
		jdbc.sql("DELETE FROM users WHERE id = :id").param("id", id).update();
	}

	@Test
	void concurrentConfirmationsReuseTheFirstSavedResult() throws Exception {
		UUID id = service.start(token).identityVerificationId();
		var queried = new CyclicBarrier(2);
		when(portOne.findVerifiedFields(id)).thenAnswer(invocation -> {
			assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
			queried.await(5, TimeUnit.SECONDS);
			return Optional.of(new VerifiedFields("2000-01-01", "test-ci-" + userId));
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
	void duplicatesAreRejectedAndExpiredPendingReservationsCanBeReclaimed() {
		var second = createSignupForSubject(UUID.randomUUID().toString());
		UUID firstId = service.start(token).identityVerificationId();
		UUID secondId = service.start(second).identityVerificationId();
		String ci = "test-ci-" + firstId;
		var fields = Optional.of(new VerifiedFields("2000-01-01", ci));
		when(portOne.findVerifiedFields(firstId)).thenReturn(fields);
		when(portOne.findVerifiedFields(secondId)).thenReturn(fields);

		assertEquals("PROFILE", service.confirm(token, firstId).nextStep());
		assertEquals(ErrorCode.SIGNUP_IDENTITY_DUPLICATE,
				assertThrows(CustomException.class, () -> service.confirm(second, secondId)).getErrorCode());
		jdbc.sql("UPDATE signup_progress SET expires_at = statement_timestamp() WHERE user_id = :id")
				.param("id", userId).update();
		assertEquals("PROFILE", service.confirm(second, secondId).nextStep());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM users WHERE id = :id AND verified_identity_key IS NOT NULL")
				.param("id", userId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM users WHERE id = :id AND birth_year = 2000 AND verified_identity_key <> :ci
				""").param("id", additionalUserId).param("ci", ci).query(Integer.class).single());
	}

	@Test
	void concurrentAccountsWithSameCiCanAdvanceOnlyOneSignup() throws Exception {
		var second = createSignupForSubject(UUID.randomUUID().toString());
		UUID firstId = service.start(token).identityVerificationId();
		UUID secondId = service.start(second).identityVerificationId();
		var queried = new CyclicBarrier(2);
		var fields = Optional.of(new VerifiedFields("2000-01-01", "test-ci-" + firstId));
		when(portOne.findVerifiedFields(any(UUID.class))).thenAnswer(invocation -> {
			queried.await(5, TimeUnit.SECONDS);
			return fields;
		});
		try (var threads = Executors.newFixedThreadPool(2)) {
			var one = threads.submit(() -> confirmationOutcome(token, firstId));
			var two = threads.submit(() -> confirmationOutcome(second, secondId));
			assertEquals(Set.of("PROFILE", "SIGNUP_IDENTITY_DUPLICATE"),
					Set.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS)));
		}
	}

	private String confirmationOutcome(VerifiedSignupToken token, UUID id) {
		try {
			return service.confirm(token, id).nextStep();
		} catch (CustomException exception) {
			return exception.getErrorCode().name();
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
			return Optional.of(new VerifiedFields("2000-01-01", "test-ci-" + userId));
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
			return Optional.of(new VerifiedFields("2000-01-01", "test-ci-" + userId));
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
			return Optional.of(new VerifiedFields("2000-01-01", "test-ci-" + userId));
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
