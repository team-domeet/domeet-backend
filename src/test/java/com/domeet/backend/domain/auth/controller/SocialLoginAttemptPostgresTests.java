package com.domeet.backend.domain.auth.controller;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.auth.social-login-attempts-enabled=true")
@AutoConfigureMockMvc
@Transactional
class SocialLoginAttemptPostgresTests {
	private static final String PATH = "/api/v1/auth/social-login-attempts";
	@Autowired private MockMvc mvc;
	@Autowired private JdbcClient jdbc;
	@Autowired private EntityManager entities;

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
}
