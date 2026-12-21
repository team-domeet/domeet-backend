package com.domeet.backend.domain.auth.controller;

import com.domeet.backend.domain.auth.client.oauth.GoogleOAuthClient;
import com.domeet.backend.domain.auth.client.oauth.KakaoOAuthClient;
import com.domeet.backend.domain.auth.client.oauth.KakaoUnlinkClient;
import com.domeet.backend.domain.auth.client.oauth.OAuthUserInfo;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.SocialAccountLinkService;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"domeet.auth.social-login-attempts-enabled=true", "DOMEET_GOOGLE_CLIENT_ID=fixture-google",
		"DOMEET_KAKAO_CLIENT_ID=fixture-kakao", "domeet.auth.kakao-unlink-enabled=true"})
@AutoConfigureMockMvc
@Transactional
class SocialAccountLinkPostgresTests {
	private static final String BASE = "/api/v1/auth/";
	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;
	@Autowired LoginSessionService sessions;
	@Autowired SocialAccountLinkService links;
	@MockitoSpyBean GoogleOAuthClient google;
	@MockitoSpyBean KakaoOAuthClient kakao;
	@MockitoBean KakaoUnlinkClient kakaoUnlink;

	@Test
	void withdrawalWithoutGoogleDoesNotReturnAnotherMembersSubject() throws Exception {
		member("GOOGLE", UUID.randomUUID().toString());
		long kakaoMember = member("KAKAO", UUID.randomUUID().toString());
		mvc.perform(delete("/api/v1/users/me").header("Authorization", authorization(kakaoMember)))
				.andExpect(status().isNoContent())
				.andExpect(header().doesNotExist("X-Domeet-Google-Unlink-Subject"));
	}

	@Test
	void withdrawalRevokesBothProvidersAndAllowsFreshSignup() throws Exception {
		String googleSubject = UUID.randomUUID().toString();
		String kakaoSubject = UUID.randomUUID().toString();
		long user = member("GOOGLE", googleSubject);
		jdbc.sql("INSERT INTO social_accounts (user_id,provider,provider_user_id) VALUES (:user,'KAKAO',:subject)")
				.param("user", user).param("subject", kakaoSubject).update();
		var firstDevice = sessions.issue(user);
		var secondDevice = sessions.issue(user);
		String token = "Bearer " + firstDevice.accessToken();
		var linkAttempt = attempt(token, "GOOGLE");
		jdbc.sql("""
				INSERT INTO user_push_tokens (user_id, session_id, push_token, platform, is_active, last_registered_at, created_at)
				SELECT user_id, id, 'withdrawal-' || id, 'ANDROID', true, now(), now()
				FROM user_sessions WHERE user_id = :user
				""").param("user", user).update();
		mvc.perform(delete("/api/v1/users/me").header("Authorization", token)).andExpect(status().isNoContent())
				.andExpect(header().string("X-Domeet-Google-Unlink-Subject", googleSubject));
		verify(kakaoUnlink).unlink(kakaoSubject);
		assertEquals(0, jdbc.sql("SELECT count(*) FROM social_accounts WHERE user_id=:user").param("user", user).query(Integer.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM user_push_tokens WHERE user_id=:user").param("user", user).query(Integer.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM social_login_attempts WHERE id=:id")
				.param("id", UUID.fromString(linkAttempt.path("attemptId").asString())).query(Integer.class).single());
		for (var device : List.of(firstDevice, secondDevice)) {
			mvc.perform(post(BASE + "token-refreshes").contentType(MediaType.APPLICATION_JSON)
					.content(JsonMapper.shared().writeValueAsString(Map.of("refreshToken", device.refreshToken()))))
					.andExpect(status().isUnauthorized());
		}
		doReturn(new OAuthUserInfo(SocialProvider.GOOGLE, googleSubject, null)).when(google).authenticate("withdrawn-google");
		mvc.perform(post(BASE + "social-logins").contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(Map.of("provider", "GOOGLE", "idToken", "withdrawn-google"))))
				.andExpect(status().isOk()).andExpect(jsonPath("$.result").value("SIGNUP_REQUIRED"));
		var kakaoAttempt = body(mvc.perform(post(BASE + "social-login-attempts").contentType(MediaType.APPLICATION_JSON)
				.content("{\"provider\":\"KAKAO\"}")).andExpect(status().isCreated()));
		doReturn(new OAuthUserInfo(SocialProvider.KAKAO, kakaoSubject, kakaoAttempt.path("nonce").asString()))
				.when(kakao).authenticate("withdrawn-kakao");
		send("social-logins", token, proof("KAKAO", "withdrawn-kakao", kakaoAttempt))
				.andExpect(status().isOk()).andExpect(jsonPath("$.result").value("SIGNUP_REQUIRED"));
	}

	@Test
	void requiresExistingProofAndSameSessionThenLinksOnce() throws Exception {
		String googleSubject = UUID.randomUUID().toString();
		String kakaoSubject = UUID.randomUUID().toString();
		long user = member("GOOGLE", googleSubject);
		String token = authorization(user);
		String otherSession = authorization(user);
		mvc.perform(get(BASE + "social-accounts").header("Authorization", token))
				.andExpect(status().isOk()).andExpect(jsonPath("$.providers[0]").value("GOOGLE"));
		var existing = attempt(token, "GOOGLE");
		doReturn(new OAuthUserInfo(SocialProvider.GOOGLE, googleSubject, existing.path("nonce").asString()))
				.when(google).authenticate("existing-proof");
		var existingProof = proof("GOOGLE", "existing-proof", existing);
		var reauth = Map.of("existing", existingProof, "targetProvider", "KAKAO");
		var target = body(send("social-account-link-reauthentications", token, reauth).andExpect(status().isCreated()));
		doReturn(new OAuthUserInfo(SocialProvider.KAKAO, kakaoSubject, target.path("nonce").asString()))
				.when(kakao).authenticate("target-proof");
		var targetProof = proof("KAKAO", "target-proof", target);
		send("social-account-links", otherSession, targetProof).andExpect(status().isUnauthorized());
		send("social-account-links", token, targetProof).andExpect(status().isCreated())
				.andExpect(jsonPath("$.providers.length()").value(2));
		assertEquals(user, jdbc.sql("SELECT user_id FROM social_accounts WHERE provider='KAKAO' AND provider_user_id=:subject")
				.param("subject", kakaoSubject).query(Long.class).single());
		send("social-account-links", token, targetProof).andExpect(status().isUnauthorized());
		send("social-account-link-reauthentications", token, reauth).andExpect(status().isUnauthorized());
		var loginAttempt = body(mvc.perform(post(BASE + "social-login-attempts").contentType(MediaType.APPLICATION_JSON)
				.content("{\"provider\":\"KAKAO\"}")).andExpect(status().isCreated()));
		doReturn(new OAuthUserInfo(SocialProvider.KAKAO, kakaoSubject, loginAttempt.path("nonce").asString()))
				.when(kakao).authenticate("new-login");
		send("social-logins", token, proof("KAKAO", "new-login", loginAttempt))
				.andExpect(status().isOk()).andExpect(jsonPath("$.result").value("LOGGED_IN"));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void concurrentLinksToSameSocialSubjectCreateOnlyOneAssociation() throws Exception {
		String firstSubject = UUID.randomUUID().toString();
		String secondSubject = UUID.randomUUID().toString();
		String targetSubject = UUID.randomUUID().toString();
		long first = member("KAKAO", firstSubject);
		long second = member("KAKAO", secondSubject);
		try {
			String firstToken = authorization(first);
			String secondToken = authorization(second);
			var firstReauth = links.start(firstToken, SocialProvider.KAKAO);
			var secondReauth = links.start(secondToken, SocialProvider.KAKAO);
			doReturn(new OAuthUserInfo(SocialProvider.KAKAO, firstSubject, firstReauth.nonce())).when(kakao).authenticate("first-kakao");
			doReturn(new OAuthUserInfo(SocialProvider.KAKAO, secondSubject, secondReauth.nonce())).when(kakao).authenticate("second-kakao");
			var firstTarget = links.reauthenticate(firstToken, SocialProvider.KAKAO, firstReauth.attemptId(), "first-kakao", SocialProvider.GOOGLE);
			var secondTarget = links.reauthenticate(secondToken, SocialProvider.KAKAO, secondReauth.attemptId(), "second-kakao", SocialProvider.GOOGLE);
			doReturn(new OAuthUserInfo(SocialProvider.GOOGLE, targetSubject, firstTarget.nonce())).when(google).authenticate("first-google");
			doReturn(new OAuthUserInfo(SocialProvider.GOOGLE, targetSubject, secondTarget.nonce())).when(google).authenticate("second-google");
			var barrier = new CyclicBarrier(2);
			try (var executor = Executors.newFixedThreadPool(2)) {
				var a = executor.submit(() -> linkConcurrently(barrier, firstToken, firstTarget.attemptId(), "first-google"));
				var b = executor.submit(() -> linkConcurrently(barrier, secondToken, secondTarget.attemptId(), "second-google"));
				assertEquals(1, List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)).stream().filter(Boolean::booleanValue).count());
			}
			assertEquals(1, jdbc.sql("SELECT count(*) FROM social_accounts WHERE provider='GOOGLE' AND provider_user_id=:subject")
					.param("subject", targetSubject).query(Integer.class).single());
		} finally {
			jdbc.sql("DELETE FROM user_sessions WHERE user_id IN (:first,:second)").param("first", first).param("second", second).update();
			jdbc.sql("DELETE FROM social_accounts WHERE user_id IN (:first,:second)").param("first", first).param("second", second).update();
			jdbc.sql("DELETE FROM users WHERE id IN (:first,:second)").param("first", first).param("second", second).update();
		}
	}

	private boolean linkConcurrently(CyclicBarrier barrier, String token, UUID attempt, String proof) throws Exception {
		barrier.await(10, TimeUnit.SECONDS);
		try {
			links.link(token, SocialProvider.GOOGLE, attempt, proof);
			return true;
		} catch (CustomException exception) {
			assertEquals(ErrorCode.SOCIAL_ACCOUNT_LINK_CONFLICT, exception.getErrorCode());
			return false;
		}
	}

	@Test
	void refusesOtherMembersAccountAndUnrelatedExistingProof() throws Exception {
		String existingSubject = UUID.randomUUID().toString();
		String otherSubject = UUID.randomUUID().toString();
		long user = member("GOOGLE", existingSubject);
		member("KAKAO", otherSubject);
		String token = authorization(user);
		var existing = attempt(token, "GOOGLE");
		doReturn(new OAuthUserInfo(SocialProvider.GOOGLE, existingSubject, existing.path("nonce").asString()))
				.when(google).authenticate("valid-existing");
		var target = body(send("social-account-link-reauthentications", token,
				Map.of("existing", proof("GOOGLE", "valid-existing", existing), "targetProvider", "KAKAO"))
				.andExpect(status().isCreated()));
		doReturn(new OAuthUserInfo(SocialProvider.KAKAO, otherSubject, target.path("nonce").asString()))
				.when(kakao).authenticate("already-linked");
		send("social-account-links", token, proof("KAKAO", "already-linked", target))
				.andExpect(status().isConflict());
		var another = attempt(token, "GOOGLE");
		doReturn(new OAuthUserInfo(SocialProvider.GOOGLE, "unrelated", another.path("nonce").asString()))
				.when(google).authenticate("unrelated-proof");
		send("social-account-link-reauthentications", token,
				Map.of("existing", proof("GOOGLE", "unrelated-proof", another), "targetProvider", "KAKAO"))
				.andExpect(status().isForbidden());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM social_accounts WHERE user_id=:user").param("user", user).query(Integer.class).single());
	}

	private long member(String provider, String subject) {
		long id = jdbc.sql("INSERT INTO users (status) VALUES ('ACTIVE') RETURNING id").query(Long.class).single();
		jdbc.sql("INSERT INTO social_accounts (user_id, provider, provider_user_id) VALUES (:id, :provider, :subject)")
				.param("id", id).param("provider", provider).param("subject", subject).update();
		return id;
	}

	private String authorization(long user) { return "Bearer " + sessions.issue(user).accessToken(); }

	private JsonNode attempt(String token, String provider) throws Exception {
		return body(send("social-account-link-attempts", token, Map.of("provider", provider)).andExpect(status().isCreated()));
	}

	private Map<String, String> proof(String provider, String token, JsonNode attempt) {
		return Map.of("provider", provider, "idToken", token, "attemptId", attempt.path("attemptId").asString());
	}

	private ResultActions send(String path, String token, Map<?, ?> request) throws Exception {
		return mvc.perform(post(BASE + path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(request)));
	}

	private JsonNode body(ResultActions result) throws Exception {
		return JsonMapper.shared().readTree(result.andReturn().getResponse().getContentAsString());
	}
}
