package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupCreationAuthenticationPostgresTests extends GroupTestSupport {

	@MockitoSpyBean
	private LoginSessionService guardedSessions;

	@Test
	void refusesSessionRevokedWhileCreationWaitsForAccountLock() throws Exception {
		String authorization = "Bearer " + sessions.issue(900000001).accessToken();
		var authenticated = new CountDownLatch(1);
		var proceed = new CountDownLatch(1);
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			authenticated.countDown();
			if (!proceed.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Session revalidation did not proceed");
			}
			return result;
		}).when(guardedSessions).requireActiveMember(authorization);
		try (var executor = Executors.newSingleThreadExecutor()) {
			var response = executor.submit(() -> mvc.perform(post("/api/v1/groups")
					.header("Authorization", authorization).header("Idempotency-Key", UUID.randomUUID().toString())
					.contentType(MediaType.APPLICATION_JSON).content(JsonMapper.shared().writeValueAsString(payload())))
					.andReturn().getResponse());
			try {
				assertTrue(authenticated.await(10, TimeUnit.SECONDS));
				sessions.logout(authorization);
			} finally {
				proceed.countDown();
			}
			assertEquals(401, response.get(20, TimeUnit.SECONDS).getStatus());
			assertEquals(0, groupCount());
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"PENDING", "WITHDRAWN"})
	void rejectsNonActiveMemberWithPreviouslyValidToken(String state) throws Exception {
		String authorization = "Bearer " + sessions.issue(900000001).accessToken();
		jdbc.sql("UPDATE users SET status=:state WHERE id=900000001").param("state", state).update();
		reject(authorization);
	}

	@Test
	void rejectsRevokedExpiredAndTamperedSessions() throws Exception {
		String authorization = "Bearer " + sessions.issue(900000001).accessToken();
		sessions.logout(authorization);
		reject(authorization);
		authorization = "Bearer " + sessions.issue(900000001).accessToken();
		jdbc.sql("UPDATE user_sessions SET expires_at=statement_timestamp() WHERE user_id=900000001").update();
		reject(authorization);
		reject(authorization + "invalid");
	}

	private void reject(String authorization) throws Exception {
		mvc.perform(post("/api/v1/groups").header("Authorization", authorization)
				.header("Idempotency-Key", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON).content(JsonMapper.shared().writeValueAsString(payload())))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
		assertEquals(0, groupCount());
	}
}
