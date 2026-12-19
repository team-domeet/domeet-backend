package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "DOMEET_ACCESS_TOKEN_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Transactional
class PushTokenPostgresTests {
	private static final String PATH = "/api/v1/notifications/push-token";
	@Autowired private MockMvc mvc;
	@Autowired private JdbcClient jdbc;
	@Autowired private LoginSessionService sessions;

	@Test
	void replacesTheCurrentDeviceTokenWithoutAffectingAnotherDevice() throws Exception {
		long user = createUser();
		var firstDevice = authorization(user);
		var secondDevice = authorization(user);
		register(firstDevice, "first-token").andExpect(status().isNoContent())
				.andExpect(header().string("Cache-Control", "no-store"));
		register(firstDevice, "first-token").andExpect(status().isNoContent());
		register(secondDevice, "second-device").andExpect(status().isNoContent());
		register(firstDevice, "new-token").andExpect(status().isNoContent());
		assertThat(activeTokens(user)).containsExactly("new-token", "second-device");

		mvc.perform(delete(PATH).header("Authorization", firstDevice)).andExpect(status().isNoContent());
		mvc.perform(delete(PATH).header("Authorization", firstDevice)).andExpect(status().isNoContent());
		assertThat(activeTokens(user)).containsExactly("second-device");
	}

	@Test
	void movesAReusedDeviceTokenAndDeletesItsRegistrationWithTheOwningAccount() throws Exception {
		long previous = createUser();
		long current = createUser();
		var previousDevice = authorization(previous);
		var currentDevice = authorization(current);
		register(previousDevice, "shared-device").andExpect(status().isNoContent());
		register(currentDevice, "shared-device").andExpect(status().isNoContent());

		mvc.perform(delete(PATH).header("Authorization", previousDevice)).andExpect(status().isNoContent());
		assertThat(activeTokens(previous)).isEmpty();
		assertThat(activeTokens(current)).containsExactly("shared-device");
		mvc.perform(delete("/api/v1/users/me").header("Authorization", currentDevice)).andExpect(status().isNoContent());
		assertThat(jdbc.sql("SELECT count(*) FROM user_push_tokens WHERE push_token='shared-device'")
				.query(Long.class).single()).isZero();
	}

	@Test
	void rejectsInvalidInputAndRevokedSessions() throws Exception {
		long user = createUser();
		var authorization = authorization(user);
		mvc.perform(delete(PATH)).andExpect(status().isUnauthorized());
		register(authorization, "bad token").andExpect(status().isBadRequest());
		register(authorization, "current-device").andExpect(status().isNoContent());
		mvc.perform(post("/api/v1/auth/logouts").header("Authorization", authorization))
				.andExpect(status().isNoContent());
		register(authorization, "valid-token").andExpect(status().isUnauthorized());
		assertThat(activeTokens(user)).isEmpty();

		var secondDevice = authorization(user);
		var thirdDevice = authorization(user);
		register(secondDevice, "second-token").andExpect(status().isNoContent());
		register(thirdDevice, "third-token").andExpect(status().isNoContent());
		mvc.perform(post("/api/v1/auth/all-device-logouts").header("Authorization", secondDevice))
				.andExpect(status().isNoContent());
		assertThat(activeTokens(user)).isEmpty();
	}

	private ResultActions register(String authorization, String token) throws Exception {
		return mvc.perform(put(PATH).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
				.content("{\"token\":\"" + token + "\",\"platform\":\"ANDROID\"}"));
	}

	private long createUser() {
		return jdbc.sql("INSERT INTO users(status) VALUES ('ACTIVE') RETURNING id").query(Long.class).single();
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}

	private java.util.List<String> activeTokens(long userId) {
		return jdbc.sql("SELECT push_token FROM user_push_tokens WHERE user_id=:id AND is_active ORDER BY push_token")
				.param("id", userId).query(String.class).list();
	}
}
