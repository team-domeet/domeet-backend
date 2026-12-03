package com.domeet.backend.domain.auth.service;

import com.domeet.backend.global.exception.CustomException;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class LoginSessionPostgresTests {

	private static final byte[] SIGNING_KEY = new byte[32];

	@Autowired
	private LoginSessionService loginSessions;

	@Autowired
	private SignupTokenIssuer signupTokens;

	@Autowired
	private JdbcClient jdbc;

	@DynamicPropertySource
	static void signingKeys(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(SIGNING_KEY));
		registry.add("DOMEET_SIGNUP_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(SIGNING_KEY));
	}

	@Test
	void issuesIndependentSessionsWithHashedRefreshTokens() throws Exception {
		long userId = createUser("ACTIVE");
		try {
			var first = loginSessions.issue(userId);
			var second = loginSessions.issue(userId);
			assertNotEquals(first.refreshToken(), second.refreshToken());

			UUID firstId = verifyAccessToken(first.accessToken(), userId);
			UUID secondId = verifyAccessToken(second.accessToken(), userId);
			assertNotEquals(firstId, secondId);
			assertEquals(1800, first.accessTokenExpiresIn());
			assertEquals(2, jdbc.sql("SELECT count(*) FROM user_sessions WHERE user_id = :id")
					.param("id", userId).query(Integer.class).single());

			var stored = jdbc.sql("""
					SELECT refresh_token_hash, expires_at, last_active_at, created_at
					FROM user_sessions WHERE id = :id
					""").param("id", firstId).query((row, index) -> new StoredSession(
							row.getString("refresh_token_hash"), row.getTimestamp("expires_at").toInstant(),
							row.getTimestamp("last_active_at").toInstant(), row.getTimestamp("created_at").toInstant()))
					.single();
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(first.refreshToken().getBytes(StandardCharsets.US_ASCII));
			assertEquals(HexFormat.of().formatHex(digest), stored.refreshHash());
			assertNotEquals(first.refreshToken(), stored.refreshHash());
			assertEquals(stored.createdAt(), stored.lastActiveAt());
			assertEquals(Duration.ofDays(30), Duration.between(stored.lastActiveAt(), stored.expiresAt()));
			assertThrows(org.springframework.security.oauth2.jwt.BadJwtException.class,
					() -> signupTokens.verifyGoogleToken(first.accessToken()));
		} finally {
			removeUserAndSessions(userId);
		}
	}

	@Test
	void doesNotIssueSessionIfMemberIsNotActive() {
		long userId = createUser("WITHDRAWN");
		try {
			assertThrows(CustomException.class, () -> loginSessions.issue(userId));
			assertEquals(0, jdbc.sql("SELECT count(*) FROM user_sessions WHERE user_id = :id")
					.param("id", userId).query(Integer.class).single());
		} finally {
			removeUserAndSessions(userId);
		}
	}

	private UUID verifyAccessToken(String value, long userId) throws Exception {
		var token = SignedJWT.parse(value);
		assertTrue(token.verify(new MACVerifier(SIGNING_KEY)));
		assertEquals("at+jwt", token.getHeader().getType().toString());
		var claims = token.getJWTClaimsSet();
		assertEquals("domeet", claims.getIssuer());
		assertEquals(java.util.List.of("domeet-api"), claims.getAudience());
		assertEquals(Long.toString(userId), claims.getSubject());
		assertEquals(Duration.ofMinutes(30), Duration.between(claims.getIssueTime().toInstant(),
				claims.getExpirationTime().toInstant()));
		return UUID.fromString(claims.getStringClaim("sid"));
	}

	private long createUser(String status) {
		return jdbc.sql("INSERT INTO users (status) VALUES (:status) RETURNING id")
				.param("status", status).query(Long.class).single();
	}

	private void removeUserAndSessions(long userId) {
		jdbc.sql("DELETE FROM user_sessions WHERE user_id = :id").param("id", userId).update();
		jdbc.sql("DELETE FROM users WHERE id = :id").param("id", userId).update();
	}

	private record StoredSession(String refreshHash, Instant expiresAt, Instant lastActiveAt, Instant createdAt) {
	}
}
