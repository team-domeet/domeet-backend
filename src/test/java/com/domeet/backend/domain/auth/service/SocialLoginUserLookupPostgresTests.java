package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.Result;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.State;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
class SocialLoginUserLookupPostgresTests {

	@Autowired
	private JdbcClient jdbcClient;

	@Autowired
	private SocialLoginUserLookup userLookup;

	@ParameterizedTest
	@CsvSource({
			"ACTIVE, EXISTING_USER",
			"PENDING, SIGNUP_INCOMPLETE",
			"WITHDRAWN, WITHDRAWN_USER"
	})
	void findsAndClassifiesGoogleUser(String status, State state) {
		String subject = UUID.randomUUID().toString();
		long userId = insertUser(status);
		linkAccount(userId, "GOOGLE", subject);
		linkAccount(insertUser("ACTIVE"), "KAKAO", subject);

		assertEquals(new Result(state, userId), userLookup.findUser(SocialProvider.GOOGLE, subject));
	}

	@Test
	void doesNotMatchAnAccountFromAnotherProvider() {
		String subject = UUID.randomUUID().toString();
		linkAccount(insertUser("ACTIVE"), "KAKAO", subject);

		assertEquals(new Result(State.NO_LINKED_USER, null), userLookup.findUser(SocialProvider.GOOGLE, subject));
	}

	@Test
	void returnsNoLinkedUserForUnknownSubject() {
		assertEquals(new Result(State.NO_LINKED_USER, null),
				userLookup.findUser(SocialProvider.GOOGLE, UUID.randomUUID().toString()));
	}

	@Test
	void rejectsSocialAccountWithoutUser() {
		long userId = insertUser("PENDING");
		jdbcClient.sql("DELETE FROM users WHERE id = :id").param("id", userId).update();

		assertSqlState("23503", () -> linkAccount(userId, "GOOGLE", UUID.randomUUID().toString()));
	}

	@Test
	void rejectsLinkingSameProviderAccountToAnotherUser() {
		String subject = UUID.randomUUID().toString();
		linkAccount(insertUser("ACTIVE"), "GOOGLE", subject);
		long otherUserId = insertUser("PENDING");

		assertSqlState("23505", () -> linkAccount(otherUserId, "GOOGLE", subject));
	}

	@Test
	void rejectsLinkingSecondAccountFromSameProviderToUser() {
		long userId = insertUser("ACTIVE");
		linkAccount(userId, "GOOGLE", UUID.randomUUID().toString());

		assertSqlState("23505", () -> linkAccount(userId, "GOOGLE", UUID.randomUUID().toString()));
	}

	@Test
	void rejectsUnknownUserStatus() {
		assertSqlState("23514", () -> insertUser("UNKNOWN"));
	}

	@Test
	void rejectsUnknownProvider() {
		long userId = insertUser("PENDING");

		assertSqlState("23514", () -> linkAccount(userId, "UNKNOWN", UUID.randomUUID().toString()));
	}

	private long insertUser(String status) {
		return jdbcClient.sql("INSERT INTO users (status) VALUES (:status) RETURNING id")
				.param("status", status)
				.query(Long.class)
				.single();
	}

	private void linkAccount(long userId, String provider, String subject) {
		jdbcClient.sql("""
				INSERT INTO social_accounts (user_id, provider, provider_user_id)
				VALUES (:memberId, :provider, :subject)
				""")
				.param("memberId", userId)
				.param("provider", provider)
				.param("subject", subject)
				.update();
	}

	private void assertSqlState(String expected, Executable operation) {
		var exception = assertThrows(DataIntegrityViolationException.class, operation);
		assertEquals(expected, ((SQLException) exception.getMostSpecificCause()).getSQLState());
	}
}
