package com.domeet.backend.domain.matching.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.util.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MatchingSelectionUnavailablePostgresTests {
	private static final long USER_ID = 930000001;

	@Autowired
	JdbcClient jdbc;
	@Autowired
	MockMvc mvc;
	@Autowired
	LoginSessionService sessions;

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@BeforeEach
	void userFixture() {
		jdbc.sql("DELETE FROM user_sessions WHERE user_id=:userId").param("userId", USER_ID).update();
		jdbc.sql("DELETE FROM users WHERE id=:userId").param("userId", USER_ID).update();
		jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (:userId,'ACTIVE')")
				.param("userId", USER_ID).update();
	}

	@AfterEach
	void cleanup() {
		jdbc.sql("DELETE FROM user_sessions WHERE user_id=:userId").param("userId", USER_ID).update();
		jdbc.sql("DELETE FROM users WHERE id=:userId").param("userId", USER_ID).update();
	}

	@Test
	void failsClosedWhenCurrentGroupSelectionIntegrationIsUnavailable() throws Exception {
		mvc.perform(post("/api/v1/groups/1/match-requests")
				.header("Authorization", "Bearer " + sessions.issue(USER_ID).accessToken()))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("MATCH_INTEGRATION_UNAVAILABLE"));
	}
}
