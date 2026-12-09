package com.domeet.backend.domain.user.repository;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.Result;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.State;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup;
import com.domeet.backend.domain.user.entity.User;
import com.domeet.backend.domain.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class UserRepositoryPostgresTests {

	private static final Instant ORIGINAL_CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");
	private static final Instant ORIGINAL_UPDATED_AT = Instant.parse("2026-01-02T03:04:05Z");

	@Autowired
	private UserRepository users;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private SocialLoginUserLookup userLookup;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void persistsPendingUserAndReloadsDatabaseGeneratedIdAndTimestamps() {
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

	@Test
	void updatesModifiedTimeAndPreservesCreatedTimeWhenManagedUserChanges() {
		Long id = createUserWithPastTimestamps();
		User user = users.findById(id).orElseThrow();
		// Auditing 검증을 위해 미구현 회원 기능이나 공개 setter를 추가하지 않고 변경 감지만 재현한다.
		ReflectionTestUtils.setField(user, "birthYear", Short.valueOf((short) 1990));
		Instant beforeFlush = Instant.now();
		users.flush();
		Instant afterFlush = Instant.now();
		entityManager.clear();

		User reloaded = users.findById(id).orElseThrow();
		assertEquals(Short.valueOf((short) 1990), reloaded.getBirthYear());
		assertEquals(ORIGINAL_CREATED_AT, reloaded.getCreatedAt());
		assertTrue(reloaded.getUpdatedAt().isAfter(ORIGINAL_UPDATED_AT));
		assertFalse(reloaded.getUpdatedAt().isBefore(beforeFlush.minusMillis(1)));
		assertFalse(reloaded.getUpdatedAt().isAfter(afterFlush.plusMillis(1)));
	}

	@Test
	void leavesTimestampsUnchangedWhenUserIsOnlyRead() {
		Long id = createUserWithPastTimestamps();
		users.findById(id).orElseThrow();
		users.flush();
		entityManager.clear();

		User reloaded = users.findById(id).orElseThrow();
		assertEquals(ORIGINAL_CREATED_AT, reloaded.getCreatedAt());
		assertEquals(ORIGINAL_UPDATED_AT, reloaded.getUpdatedAt());
	}

	@Test
	void bulkUpdatesDoNotApplyEntityAuditing() {
		Long id = createUserWithPastTimestamps();
		users.findById(id).orElseThrow();
		int updated = entityManager.createQuery("UPDATE User u SET u.birthYear = :birthYear WHERE u.id = :id")
				.setParameter("birthYear", Short.valueOf((short) 1990))
				.setParameter("id", id)
				.executeUpdate();
		entityManager.clear();

		User reloaded = users.findById(id).orElseThrow();
		assertEquals(1, updated);
		assertEquals(Short.valueOf((short) 1990), reloaded.getBirthYear());
		assertEquals(ORIGINAL_CREATED_AT, reloaded.getCreatedAt());
		assertEquals(ORIGINAL_UPDATED_AT, reloaded.getUpdatedAt());
	}

	@ParameterizedTest
	@EnumSource(UserStatus.class)
	void readsExistingJdbcUsersWithTheirStatusAndVerificationFields(UserStatus status) {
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
	void existingAuthLookupFindsUserCreatedThroughJpa() {
		User user = users.saveAndFlush(User.createPending());
		String subject = UUID.randomUUID().toString();
		linkGoogleAccount(user.getId(), subject);

		assertEquals(new Result(State.SIGNUP_INCOMPLETE, user.getId()), userLookup.findUser(SocialProvider.GOOGLE, subject));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void rollsBackJpaUserAndJdbcSocialAccountTogether() {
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

	private Long createUserWithPastTimestamps() {
		return jdbc.sql("""
				INSERT INTO users (status, created_at, updated_at)
				VALUES ('PENDING', TIMESTAMPTZ '2026-01-01 00:00:00+00', TIMESTAMPTZ '2026-01-02 03:04:05+00')
				RETURNING id
				""").query(Long.class).single();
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
