package com.domeet.backend.domain.auth.controller;

import org.springframework.transaction.PlatformTransactionManager;
import com.domeet.backend.domain.auth.client.oauth.GoogleOAuthClient;
import com.domeet.backend.domain.auth.client.oauth.OAuthClientFactory;
import com.domeet.backend.domain.auth.client.oauth.OAuthUserInfo;
import com.domeet.backend.domain.auth.enums.SignupStep;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.AuthService;
import com.domeet.backend.domain.auth.service.SocialLoginAttemptService;
import com.domeet.backend.domain.auth.service.SocialAccountLinkService;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.IdentityVerificationService;
import com.domeet.backend.domain.auth.service.SignupService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.Result;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup.State;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.exception.GlobalExceptionHandler;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTests {

	private static final byte[] TEST_SIGNING_KEY = new byte[32];

	private final OAuthClientFactory factory = mock(OAuthClientFactory.class);
	private final GoogleOAuthClient verifier = mock(GoogleOAuthClient.class);
	private final SocialLoginUserLookup userLookup = mock(SocialLoginUserLookup.class);
	private final SignupService signup = mock(SignupService.class);
	private final LoginSessionService sessions = mock(LoginSessionService.class);
	private final MockMvc mvc = buildMvc(Base64.getEncoder().encodeToString(TEST_SIGNING_KEY));

	@Test
	void rejectsBlankIdTokenBeforeVerifying() throws Exception {
		mvc.perform(post("/api/v1/auth/social-logins")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"provider":"GOOGLE","idToken":" "}
						"""))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(verifier);
	}

	@Test
	void issuesSignedSignupTokenForUnlinkedGoogleAccount() throws Exception {
		stubVerifiedGoogleUser(new Result(State.NO_LINKED_USER, null));

		String body = performGoogleLogin()
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
				.andExpect(jsonPath("$.result").value("SIGNUP_REQUIRED"))
				.andExpect(jsonPath("$.nextStep").value("TERMS"))
				.andExpect(jsonPath("$.accessToken").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		SignedJWT token = SignedJWT.parse(JsonMapper.shared().readTree(body).get("signupToken").asString());
		assertEquals(JWSAlgorithm.HS256, token.getHeader().getAlgorithm());
		assertEquals("signup+jwt", token.getHeader().getType().getType());
		assertTrue(token.verify(new MACVerifier(TEST_SIGNING_KEY)));
		var claims = token.getJWTClaimsSet();
		assertEquals("domeet", claims.getIssuer());
		assertEquals(List.of("domeet-signup"), claims.getAudience());
		assertEquals("google-subject", claims.getSubject());
		assertEquals("GOOGLE", claims.getStringClaim("provider"));
		assertEquals(Duration.ofMinutes(15),
				Duration.between(claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant()));
	}

	@Test
	void returnsServiceUnavailableWithoutSignupSigningKey() throws Exception {
		stubVerifiedGoogleUser(new Result(State.NO_LINKED_USER, null));

		performGoogleLogin(buildMvc("")).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("SOCIAL_LOGIN_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").isNotEmpty());
	}

	@ParameterizedTest
	@EnumSource(value = State.class, names = {"SIGNUP_INCOMPLETE", "WITHDRAWN_USER"})
	void linkedUserDoesNotReceiveSignupToken(State state) throws Exception {
		stubVerifiedGoogleUser(new Result(state, 42L));

		performGoogleLogin().andExpect(status().isNotImplemented())
				.andExpect(jsonPath("$.code").value("SOCIAL_LOGIN_NOT_IMPLEMENTED"))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.signupToken").doesNotExist());
		verify(userLookup).findUser(SocialProvider.GOOGLE, "google-subject");
	}

	@Test
	void resumesAtInterestsWhenProfileDraftIsSaved() throws Exception {
		stubVerifiedGoogleUser(new Result(State.SIGNUP_INCOMPLETE, 42L));
		when(signup.resumeStep(42L)).thenReturn(Optional.of(SignupStep.INTERESTS));

		performGoogleLogin().andExpect(status().isOk())
				.andExpect(jsonPath("$.nextStep").value("INTERESTS"))
				.andExpect(jsonPath("$.signupToken").isNotEmpty());
	}

	@Test
	void issuesSessionForActiveGoogleUser() throws Exception {
		stubVerifiedGoogleUser(new Result(State.EXISTING_USER, 42L));
		when(sessions.issue(42L)).thenReturn(new LoginSessionService.IssuedSession("access", "refresh", 1800));

		performGoogleLogin().andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
				.andExpect(jsonPath("$.result").value("LOGGED_IN"))
				.andExpect(jsonPath("$.accessToken").value("access"))
				.andExpect(jsonPath("$.refreshToken").value("refresh"))
				.andExpect(jsonPath("$.accessTokenExpiresIn").value(1800))
				.andExpect(jsonPath("$.signupToken").doesNotExist());
		verifyNoInteractions(signup);
	}

	private void stubVerifiedGoogleUser(Result result) {
		when(verifier.isConfigured()).thenReturn(true);
		when(verifier.authenticate("example")).thenReturn(new OAuthUserInfo(SocialProvider.GOOGLE, "google-subject"));
		when(userLookup.findUser(SocialProvider.GOOGLE, "google-subject")).thenReturn(result);
	}

	@Test
	void rejectsInvalidGoogleToken() throws Exception {
		when(verifier.isConfigured()).thenReturn(true);
		when(verifier.authenticate("example")).thenThrow(new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN));
		performGoogleLogin().andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_SOCIAL_TOKEN"))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
		verifyNoInteractions(userLookup);
	}

	@Test
	void returnsServiceUnavailableWithoutClientId() throws Exception {
		performGoogleLogin().andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("SOCIAL_LOGIN_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").isNotEmpty());
	}

	@Test
	void returnsServiceUnavailableWhenVerificationCannotRun() throws Exception {
		when(verifier.isConfigured()).thenReturn(true);
		when(verifier.authenticate("example")).thenThrow(new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE));
		performGoogleLogin().andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("SOCIAL_LOGIN_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").isNotEmpty());
	}

	@Test
	void returnsServiceUnavailableWhenUserLookupFails() throws Exception {
		when(verifier.isConfigured()).thenReturn(true);
		when(verifier.authenticate("example")).thenReturn(new OAuthUserInfo(SocialProvider.GOOGLE, "google-subject"));
		when(userLookup.findUser(SocialProvider.GOOGLE, "google-subject"))
				.thenThrow(new DataAccessResourceFailureException("Database unavailable"));
		performGoogleLogin().andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("SOCIAL_LOGIN_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").isNotEmpty());
	}

	private ResultActions performGoogleLogin() throws Exception {
		return performGoogleLogin(mvc);
	}

	@ParameterizedTest
	@EnumSource(SignupStep.class)
	void resumesPendingSignupAtStoredStep(SignupStep step) throws Exception {
		stubVerifiedGoogleUser(new Result(State.SIGNUP_INCOMPLETE, 42L));
		when(signup.resumeStep(42L)).thenReturn(Optional.of(step));
		performGoogleLogin()
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.result").value("SIGNUP_REQUIRED"))
				.andExpect(jsonPath("$.signupToken").isNotEmpty())
				.andExpect(jsonPath("$.nextStep").value(step.name()));
	}

	private MockMvc buildMvc(String signingKey) {
		when(factory.getClient(SocialProvider.GOOGLE)).thenReturn(verifier);
		return MockMvcBuilders.standaloneSetup(
				new AuthController(new AuthService(factory, userLookup, new SignupTokenIssuer(signingKey),
						signup, mock(IdentityVerificationService.class), new TermsService(false), sessions, mock(SocialLoginAttemptService.class), mock(PlatformTransactionManager.class)), mock(SocialLoginAttemptService.class), mock(SocialAccountLinkService.class)))
				.setControllerAdvice(new GlobalExceptionHandler()).build();
	}

	private ResultActions performGoogleLogin(MockMvc client) throws Exception {
		return client.perform(post("/api/v1/auth/social-logins")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"provider":"GOOGLE","idToken":"example"}
						"""));
	}
}
