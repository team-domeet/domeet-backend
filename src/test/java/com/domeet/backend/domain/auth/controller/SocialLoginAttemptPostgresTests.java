package com.domeet.backend.domain.auth.controller;

import com.domeet.backend.domain.auth.client.oauth.KakaoOAuthClient;
import com.domeet.backend.domain.auth.client.oauth.AppleOAuthClient;
import com.domeet.backend.domain.auth.client.oauth.OAuthUserInfo;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.SocialLoginAttemptCleanupService;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"domeet.auth.social-login-attempts-enabled=true", "DOMEET_KAKAO_CLIENT_ID=kakao-fixture",
		"DOMEET_APPLE_CLIENT_ID=apple-fixture", "DOMEET_APPLE_CLIENT_SECRET=apple-fixture-secret",
		"DOMEET_APPLE_TOKEN_ENCRYPTION_KEY=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
		"domeet.auth.apple-revocation.initial-delay-ms=3600000",
		"DOMEET_SIGNUP_TOKEN_SECRET=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE="
})
@AutoConfigureMockMvc
@Transactional
class SocialLoginAttemptPostgresTests {
	private static final String PATH = "/api/v1/auth/social-login-attempts";
	@Autowired private MockMvc mvc;
	@Autowired private JdbcClient jdbc;
	@Autowired private EntityManager entities;
	@Autowired private SocialLoginAttemptCleanupService cleanup;
	@MockitoSpyBean private KakaoOAuthClient kakao;
	@MockitoSpyBean private AppleOAuthClient apple;

	@Test
	void consumesAnAppleAttemptAndIssuesAProviderBoundSignupToken() throws Exception {
		var issued = mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
						.content("{\"provider\":\"APPLE\"}"))
				.andExpect(status().isCreated()).andReturn().getResponse();
		var attempt = JsonMapper.shared().readTree(issued.getContentAsString());
		String subject = UUID.randomUUID().toString();
		doReturn(new OAuthUserInfo(SocialProvider.APPLE, subject, attempt.path("nonce").asString(), "fixture-refresh"))
				.when(apple).authenticate("verified-apple", "valid-code");
		String body = JsonMapper.shared().writeValueAsString(java.util.Map.of("provider", "APPLE",
				"idToken", "verified-apple", "authorizationCode", "valid-code",
				"attemptId", attempt.path("attemptId").asString()));
		var response = mvc.perform(post("/api/v1/auth/social-logins").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk()).andExpect(jsonPath("$.result").value("SIGNUP_REQUIRED"))
				.andReturn().getResponse();
		var token = JsonMapper.shared().readTree(response.getContentAsString()).path("signupToken").asString();
		var claims = com.nimbusds.jwt.SignedJWT.parse(token).getJWTClaimsSet();
		assertEquals("APPLE", claims.getStringClaim("provider"));
		assertEquals(subject, claims.getSubject());
		assertTrue(jdbc.sql("SELECT EXISTS (SELECT 1 FROM apple_authorizations WHERE subject_key=encode(sha256(convert_to(:subject,'UTF8')),'hex') AND encrypted_token IS NOT NULL)")
				.param("subject", subject).query(Boolean.class).single());
		mvc.perform(post("/api/v1/auth/social-logins").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_SOCIAL_TOKEN"));
	}

	@Test
	void deletesExpiredAttemptsInBatchesAndPreservesActiveAttempts() {
		jdbc.sql("""
				INSERT INTO social_login_attempts (id, provider, nonce_hash, created_at, expires_at)
				SELECT gen_random_uuid(), 'KAKAO', decode(repeat('aa', 32), 'hex'),
				       statement_timestamp() - interval '10 minutes', statement_timestamp()
				FROM generate_series(1, 501)
				""").update();
		UUID activeId = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO social_login_attempts (id, provider, nonce_hash, created_at, expires_at, used_at)
				VALUES (:id, 'APPLE', decode(repeat('bb', 32), 'hex'), statement_timestamp(),
				        statement_timestamp() + interval '5 minutes', statement_timestamp())
				""").param("id", activeId).update();

		assertEquals(500, cleanup.deleteExpiredAttempts());
		assertEquals(1, cleanup.deleteExpiredAttempts());
		assertEquals(0, cleanup.deleteExpiredAttempts());
		assertTrue(jdbc.sql("SELECT EXISTS (SELECT 1 FROM social_login_attempts WHERE id = :id)")
				.param("id", activeId).query(Boolean.class).single());
	}

	@Test
	void issuesProviderSpecificNoncesAndStoresOnlyTheirHashes() throws Exception {
		var nonces = new java.util.HashSet<String>();
		for (String provider : java.util.List.of("KAKAO", "APPLE")) {
			var response = mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
							.content("{\"provider\":\"" + provider + "\"}"))
					.andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
					.andExpect(jsonPath("$.expiresIn").value(300))
					.andReturn().getResponse();
			var issued = JsonMapper.shared().readTree(response.getContentAsString());
			String nonce = issued.path("nonce").asString();
			assertTrue(nonce.matches("[A-Za-z0-9_-]{43}"));
			assertTrue(nonces.add(nonce));
			entities.flush();
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8));
			assertTrue(jdbc.sql("""
					SELECT EXISTS (SELECT 1 FROM social_login_attempts
					 WHERE id = :id AND provider = :provider AND nonce_hash = :hash AND used_at IS NULL
					   AND expires_at - created_at = INTERVAL '300 seconds')
					""").param("id", UUID.fromString(issued.path("attemptId").asString()))
					.param("provider", provider).param("hash", hash).query(Boolean.class).single());
		}
	}

	@Test
	void rejectsGoogleAttempts() throws Exception {
		mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"provider\":\"GOOGLE\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void consumesSuccessfulKakaoAttemptAndRejectsReplay() throws Exception {
		var issued = mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
						.content("{\"provider\":\"KAKAO\"}"))
				.andExpect(status().isCreated()).andReturn().getResponse();
		var attempt = JsonMapper.shared().readTree(issued.getContentAsString());
		doReturn(new OAuthUserInfo(SocialProvider.KAKAO, UUID.randomUUID().toString(), attempt.path("nonce").asString()))
				.when(kakao).authenticate("verified-fixture");
		String body = JsonMapper.shared().writeValueAsString(java.util.Map.of("provider", "KAKAO",
				"idToken", "verified-fixture", "attemptId", attempt.path("attemptId").asString()));
		mvc.perform(post("/api/v1/auth/social-logins").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk()).andExpect(jsonPath("$.result").value("SIGNUP_REQUIRED"));
		mvc.perform(post("/api/v1/auth/social-logins").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_SOCIAL_TOKEN"));
	}
}
