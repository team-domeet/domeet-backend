package com.domeet.backend.member.repository;

import com.domeet.backend.auth.service.SocialLoginMemberLookup;
import com.domeet.backend.auth.service.SocialLoginMemberLookup.Result;
import com.domeet.backend.auth.service.SocialLoginMemberLookup.State;
import com.domeet.backend.member.domain.User;
import com.domeet.backend.member.domain.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringBootTest
@Transactional
class UserRepositoryPostgresTests {

	@Autowired
	private UserRepository users;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private SocialLoginMemberLookup memberLookup;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void persistsPendingMemberAndReloadsDatabaseGeneratedIdAndTimestamps() {
		User saved = users.saveAndFlush(User.createPending());
		assertNotNull(saved.getId());
		entityManager.clear();
		User reloaded = users.findById(saved.getId()).orElseThrow();
		assertEquals(UserStatus.PENDING, reloaded.getStatus());
		assertNull(reloaded.getBirthYear());
		assertNull(reloaded.getVerifiedIdentityKey());
		assertNull(reloaded.getVerifiedAt());
		assertNotNull(reloaded.getCreatedAt());
		assertEquals(reloaded.getCreatedAt(), reloaded.getUpdatedAt());
		assertEquals("PENDING", jdbc.sql("SELECT status FROM users WHERE id = :id")
				.param("id", saved.getId()).query(String.class).single());
	}

	@ParameterizedTest
	@EnumSource(UserStatus.class)
	void readsExistingJdbcMembersWithTheirStatusAndVerificationFields(UserStatus status) {
		String identityKey = "test-identity-" + UUID.randomUUID();
		long id = jdbc.sql("""
				INSERT INTO users (status, birth_year, verified_identity_key, verified_at, created_at, updated_at)
				VALUES (:status, 1990, :identityKey, TIMESTAMPTZ '2026-01-02 03:04:05+00',
				        TIMESTAMPTZ '2026-01-01 00:00:00+00', TIMESTAMPTZ '2026-01-02 03:04:05+00')
				RETURNING id
				""")
				.param("status", status.name())
				.param("identityKey", identityKey)
				.query(Long.class).single();

		User user = users.findById(id).orElseThrow();

		assertEquals(status, user.getStatus());
		assertEquals(Short.valueOf((short) 1990), user.getBirthYear());
		assertEquals(identityKey, user.getVerifiedIdentityKey());
		assertEquals(Instant.parse("2026-01-02T03:04:05Z"), user.getVerifiedAt());
		assertEquals(Instant.parse("2026-01-01T00:00:00Z"), user.getCreatedAt());
		assertEquals(Instant.parse("2026-01-02T03:04:05Z"), user.getUpdatedAt());
	}

	@Test
	void existingAuthLookupFindsMemberCreatedThroughJpa() {
		User user = users.saveAndFlush(User.createPending());
		String subject = UUID.randomUUID().toString();
		linkGoogleAccount(user.getId(), subject);

		assertEquals(new Result(State.SIGNUP_INCOMPLETE, user.getId()), memberLookup.findGoogleMember(subject));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void rollsBackJpaMemberAndJdbcSocialAccountTogether() {
		String subject = UUID.randomUUID().toString();
		Long userId = new TransactionTemplate(transactionManager).execute(transaction -> {
			User user = users.saveAndFlush(User.createPending());
			linkGoogleAccount(user.getId(), subject);
			transaction.setRollbackOnly();
			return user.getId();
		});

		assertNotNull(userId);
		assertFalse(users.existsById(userId));
		assertEquals(0, jdbc.sql("""
				SELECT count(*) FROM social_accounts
				WHERE provider = 'GOOGLE' AND provider_user_id = :subject
				""").param("subject", subject).query(Integer.class).single());
	}

	private void linkGoogleAccount(long userId, String subject) {
		jdbc.sql("""
				INSERT INTO social_accounts (user_id, provider, provider_user_id)
				VALUES (:userId, 'GOOGLE', :subject)
				""")
				.param("userId", userId)
				.param("subject", subject)
				.update();
	}
}
