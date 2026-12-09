package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class LoginSessionPostgresTests {

	private static final String LOGOUT_PATH = "/api/v1/auth/logouts";
	private static final String ALL_DEVICE_LOGOUT_PATH = "/api/v1/auth/all-device-logouts";
	private static final String REFRESH_PATH = "/api/v1/auth/token-refreshes";
	private static final byte[] SIGNING_KEY = new byte[32];

	@Autowired
	private LoginSessionService loginSessions;

	@Autowired
	private SignupTokenIssuer signupTokens;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private MockMvc mvc;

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
			assertEquals(hash(first.refreshToken()), stored.refreshHash());
			assertNotEquals(first.refreshToken(), stored.refreshHash());
			assertEquals(stored.createdAt(), stored.lastActiveAt());
			assertEquals(Duration.ofDays(30), Duration.between(stored.lastActiveAt(), stored.expiresAt()));
			assertThrows(org.springframework.security.oauth2.jwt.BadJwtException.class,
					() -> signupTokens.verify(first.accessToken()));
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

	@Test
	void refreshesSameSessionAndRejectsPreviousTokenWithoutRevokingReplacement() throws Exception {
		long userId = createUser("ACTIVE");
		try {
			var original = loginSessions.issue(userId);
			UUID sessionId = verifyAccessToken(original.accessToken(), userId);
			jdbc.sql("""
					UPDATE user_sessions SET last_active_at = now() - interval '1 day',
					    expires_at = now() + interval '29 days' WHERE id = :id
					""").param("id", sessionId).update();

			var response = mvc.perform(refreshRequest(original.refreshToken())).andExpect(status().isOk())
					.andExpect(header().string("Cache-Control", "no-store"))
					.andExpect(jsonPath("$.accessTokenExpiresIn").value(1800)).andReturn().getResponse();
			var result = JsonMapper.shared().readTree(response.getContentAsString());
			String accessToken = result.get("accessToken").asString();
			String refreshToken = result.get("refreshToken").asString();
			assertNotEquals(original.accessToken(), accessToken);
			assertNotEquals(original.refreshToken(), refreshToken);
			assertEquals(sessionId, verifyAccessToken(accessToken, userId));

			assertTrue(jdbc.sql("""
					SELECT last_active_at >= created_at AND expires_at = last_active_at + interval '720 hours'
					    AND refresh_token_hash = :hash
					FROM user_sessions WHERE id = :id
					""").param("id", sessionId).param("hash", hash(refreshToken)).query(Boolean.class).single());
			assertEquals(1, jdbc.sql("SELECT count(*) FROM user_sessions WHERE user_id = :id")
					.param("id", userId).query(Integer.class).single());

			mvc.perform(refreshRequest(original.refreshToken())).andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
			mvc.perform(refreshRequest(refreshToken)).andExpect(status().isOk());
		} finally {
			removeUserAndSessions(userId);
		}
	}

	@Test
	void concurrentRequestsCanOnlyRotateTheSameTokenOnce() throws Exception {
		long userId = createUser("ACTIVE");
		try (var executor = Executors.newFixedThreadPool(2)) {
			String original = loginSessions.issue(userId).refreshToken();
			var ready = new CountDownLatch(2);
			var start = new CountDownLatch(1);
			Callable<Integer> refresh = () -> {
				ready.countDown();
				if (!start.await(10, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Concurrent test did not start");
				}
				return mvc.perform(refreshRequest(original)).andReturn().getResponse().getStatus();
			};
			var first = executor.submit(refresh);
			var second = executor.submit(refresh);
			assertTrue(ready.await(10, TimeUnit.SECONDS));
			start.countDown();
			assertEquals(java.util.Set.of(200, 401),
					java.util.Set.copyOf(java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS))));
		} finally {
			removeUserAndSessions(userId);
		}
	}

	@Test
	void rejectsExpiredRevokedAndInactiveSessionsWithoutChangingTheirHashes() throws Exception {
		long userId = createUser("ACTIVE");
		try {
			var expired = loginSessions.issue(userId);
			var revoked = loginSessions.issue(userId);
			var inactive = loginSessions.issue(userId);
			jdbc.sql("UPDATE user_sessions SET last_active_at = now() - interval '31 days', expires_at = now() WHERE id = :id")
					.param("id", verifyAccessToken(expired.accessToken(), userId)).update();
			jdbc.sql("UPDATE user_sessions SET revoked_at = now() WHERE id = :id")
					.param("id", verifyAccessToken(revoked.accessToken(), userId)).update();

			assertRefreshDenied(expired.refreshToken());
			assertRefreshDenied(revoked.refreshToken());
			jdbc.sql("UPDATE users SET status = 'WITHDRAWN' WHERE id = :id").param("id", userId).update();
			assertRefreshDenied(inactive.refreshToken());
		} finally {
			removeUserAndSessions(userId);
		}
	}

	@Test
	void rejectsMissingMalformedAndUnknownRefreshTokens() throws Exception {
		mvc.perform(post(REFRESH_PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());
		mvc.perform(refreshRequest("invalid!")).andExpect(status().isBadRequest());
		mvc.perform(refreshRequest("A".repeat(43))).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
	}

	@Test
	void logsOutOnlyTheCurrentSessionAndPreservesItsRevocationTimeOnRetry() throws Exception {
		long userId = createUser("ACTIVE");
		try {
			var current = loginSessions.issue(userId);
			var other = loginSessions.issue(userId);
			UUID currentId = verifyAccessToken(current.accessToken(), userId);
			String authorization = "Bearer " + current.accessToken();
			assertEquals(userId, loginSessions.requireActiveMember(authorization));

			mvc.perform(post(LOGOUT_PATH).header("Authorization", authorization))
					.andExpect(status().isNoContent())
					.andExpect(header().string("Cache-Control", "no-store"));
			Instant revokedAt = revocationTime(currentId);

			mvc.perform(post(LOGOUT_PATH).header("Authorization", authorization))
					.andExpect(status().isNoContent());
			assertEquals(revokedAt, revocationTime(currentId));
			assertEquals(ErrorCode.INVALID_ACCESS_TOKEN, assertThrows(CustomException.class,
					() -> loginSessions.requireActiveMember(authorization)).getErrorCode());
			mvc.perform(refreshRequest(current.refreshToken())).andExpect(status().isUnauthorized());
			assertEquals(userId, loginSessions.requireActiveMember("Bearer " + other.accessToken()));
			mvc.perform(refreshRequest(other.refreshToken())).andExpect(status().isOk());
		} finally {
			removeUserAndSessions(userId);
		}
	}

	@Test
	void logsOutAllDevicesForOnlyTheAuthenticatedMember() throws Exception {
		long userId = createUser("ACTIVE");
		long otherUserId = createUser("ACTIVE");
		try {
			var current = loginSessions.issue(userId);
			var second = loginSessions.issue(userId);
			var other = loginSessions.issue(otherUserId);
			String authorization = "Bearer " + current.accessToken();
			mvc.perform(post(ALL_DEVICE_LOGOUT_PATH).header("Authorization", authorization))
					.andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
			assertThrows(CustomException.class, () -> loginSessions.requireActiveMember(authorization));
			assertThrows(CustomException.class, () -> loginSessions.requireActiveMember("Bearer " + second.accessToken()));
			mvc.perform(refreshRequest(current.refreshToken())).andExpect(status().isUnauthorized());
			mvc.perform(refreshRequest(second.refreshToken())).andExpect(status().isUnauthorized());
			assertEquals(otherUserId, loginSessions.requireActiveMember("Bearer " + other.accessToken()));
			mvc.perform(refreshRequest(other.refreshToken())).andExpect(status().isOk());

			var newSession = loginSessions.issue(userId);
			mvc.perform(post(ALL_DEVICE_LOGOUT_PATH).header("Authorization", authorization))
					.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
			assertEquals(userId, loginSessions.requireActiveMember("Bearer " + newSession.accessToken()));
		} finally {
			removeUserAndSessions(userId);
			removeUserAndSessions(otherUserId);
		}
	}

	@Test
	void rejectsMissingOrWrongTokenForLogout() throws Exception {
		mvc.perform(post(LOGOUT_PATH)).andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", "Bearer"))
				.andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
		mvc.perform(post(LOGOUT_PATH).header("Authorization", "Bearer " + signupTokens.issue(SocialProvider.GOOGLE, "google-test")))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsInvalidSignatureExpiredTokenAndMismatchedSessionOwner() throws Exception {
		long userId = createUser("ACTIVE");
		long otherUserId = createUser("ACTIVE");
		try {
			var issued = loginSessions.issue(userId);
			var token = SignedJWT.parse(issued.accessToken());
			var claims = token.getJWTClaimsSet();
			byte[] otherKey = SIGNING_KEY.clone();
			otherKey[0] = 1;
			assertLogoutDenied(token, claims, otherKey);

			Instant expiredAt = Instant.now().minusSeconds(60);
			assertLogoutDenied(token, new JWTClaimsSet.Builder(claims)
					.issueTime(Date.from(expiredAt.minus(Duration.ofMinutes(30))))
					.expirationTime(Date.from(expiredAt)).build(), SIGNING_KEY);
			assertLogoutDenied(token, new JWTClaimsSet.Builder(claims)
					.subject(Long.toString(otherUserId)).build(), SIGNING_KEY);

			assertEquals(userId, loginSessions.requireActiveMember("Bearer " + issued.accessToken()));
		} finally {
			removeUserAndSessions(otherUserId);
			removeUserAndSessions(userId);
		}
	}

	private void assertLogoutDenied(SignedJWT original, JWTClaimsSet claims, byte[] key) throws Exception {
		var candidate = new SignedJWT(original.getHeader(), claims);
		candidate.sign(new MACSigner(key));
		mvc.perform(post(LOGOUT_PATH).header("Authorization", "Bearer " + candidate.serialize()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
	}

	@ParameterizedTest
	@ValueSource(strings = {LOGOUT_PATH, ALL_DEVICE_LOGOUT_PATH})
	void concurrentRefreshCannotLeaveTheSessionUsableAfterLogout(String logoutPath) throws Exception {
		long userId = createUser("ACTIVE");
		try (var executor = Executors.newFixedThreadPool(2)) {
			var original = loginSessions.issue(userId);
			String authorization = "Bearer " + original.accessToken();
			var refreshingSession = ALL_DEVICE_LOGOUT_PATH.equals(logoutPath) ? loginSessions.issue(userId) : original;
			var start = new CountDownLatch(1);
			var refresh = executor.submit(() -> {
				assertTrue(start.await(10, TimeUnit.SECONDS));
				return mvc.perform(refreshRequest(refreshingSession.refreshToken())).andReturn().getResponse();
			});
			var logout = executor.submit(() -> {
				assertTrue(start.await(10, TimeUnit.SECONDS));
				return mvc.perform(post(logoutPath).header("Authorization", authorization))
						.andReturn().getResponse().getStatus();
			});
			start.countDown();
			assertEquals(204, logout.get(10, TimeUnit.SECONDS));
			var response = refresh.get(10, TimeUnit.SECONDS);
			assertTrue(response.getStatus() == 200 || response.getStatus() == 401);
			if (response.getStatus() == 200) {
				var rotated = JsonMapper.shared().readTree(response.getContentAsString());
				mvc.perform(refreshRequest(rotated.get("refreshToken").asString())).andExpect(status().isUnauthorized());
				assertThrows(CustomException.class,
						() -> loginSessions.requireActiveMember("Bearer " + rotated.get("accessToken").asString()));
			}
			mvc.perform(refreshRequest(original.refreshToken())).andExpect(status().isUnauthorized());
			mvc.perform(refreshRequest(refreshingSession.refreshToken())).andExpect(status().isUnauthorized());
			assertThrows(CustomException.class, () -> loginSessions.requireActiveMember(authorization));
		} finally {
			removeUserAndSessions(userId);
		}
	}

	private Instant revocationTime(UUID sessionId) {
		return jdbc.sql("SELECT revoked_at FROM user_sessions WHERE id = :id")
				.param("id", sessionId).query((row, index) -> row.getTimestamp("revoked_at").toInstant()).single();
	}

	private void assertRefreshDenied(String token) throws Exception {
		var failure = assertThrows(CustomException.class, () -> loginSessions.refresh(token));
		assertEquals(ErrorCode.INVALID_REFRESH_TOKEN, failure.getErrorCode());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM user_sessions WHERE refresh_token_hash = :hash")
				.param("hash", hash(token)).query(Integer.class).single());
	}

	private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder refreshRequest(String token) {
		return post(REFRESH_PATH).contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(java.util.Map.of("refreshToken", token)));
	}

	private String hash(String token) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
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
