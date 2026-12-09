package com.domeet.backend.domain.auth.dto;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AuthDtoTests {

	private final JsonMapper json = JsonMapper.shared();

	@Test
	void groupedLoginRequestPreservesJsonFieldsAndHidesTokensInToString() {
		var request = new AuthRequest.SocialLogin(SocialProvider.GOOGLE, "fixture-id-token", "fixture-code", null);
		var body = json.readTree(json.writeValueAsString(request));
		assertEquals(Set.of("provider", "idToken", "authorizationCode"), body.propertyNames());
		assertEquals("GOOGLE", body.path("provider").asString());
		assertEquals("fixture-id-token", body.path("idToken").asString());
		assertFalse(request.toString().contains("fixture-id-token"));
		assertFalse(request.toString().contains("fixture-code"));
	}

	@Test
	void groupedSignupResponsePreservesJsonFieldsAndHidesTokenInToString() {
		var response = new AuthResponse.SignupRequired("fixture-signup-token");
		var body = json.readTree(json.writeValueAsString(response));
		assertEquals(Set.of("result", "signupToken", "nextStep"), body.propertyNames());
		assertEquals("SIGNUP_REQUIRED", body.path("result").asString());
		assertEquals("TERMS", body.path("nextStep").asString());
		assertEquals("fixture-signup-token", body.path("signupToken").asString());
		assertFalse(response.toString().contains("fixture-signup-token"));
	}
}
