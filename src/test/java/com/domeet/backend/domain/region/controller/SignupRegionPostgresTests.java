package com.domeet.backend.domain.region.controller;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SignupRegionPostgresTests {

	private static final String PATH = "/api/v1/auth/signup/region-resolutions";
	private static final String SEOGYO = "{\"longitude\":126.92379,\"latitude\":37.55491}";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private SignupTokenIssuer signupTokens;

	@DynamicPropertySource
	static void signupTokenKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_SIGNUP_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@Test
	void resolvesAdministrativeDongWithSignupTokenWithoutStoringLocation() throws Exception {
		String token = "Bearer " + signupTokens.issue(SocialProvider.GOOGLE, UUID.randomUUID().toString());
		resolve(token, SEOGYO).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.code").value("1144066000"))
				.andExpect(jsonPath("$.level").value("EUPMYEONDONG"));
		resolve(token, "{\"longitude\":0,\"latitude\":0}").andExpect(status().isNotFound());
		resolve(token, "{\"longitude\":37,\"latitude\":126}").andExpect(status().isBadRequest());
	}

	@Test
	void rejectsMissingOrInvalidSignupToken() throws Exception {
		mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(SEOGYO))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_SIGNUP_TOKEN"));
		resolve("Bearer not-a-signup-token", SEOGYO)
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_SIGNUP_TOKEN"));
	}

	private ResultActions resolve(String authorization, String body) throws Exception {
		return mvc.perform(post(PATH).header("Authorization", authorization)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}
}
