package com.domeet.backend.domain.auth.controller;

import org.springframework.transaction.PlatformTransactionManager;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.client.oauth.OAuthClientFactory;
import com.domeet.backend.domain.auth.service.AuthService;
import com.domeet.backend.domain.auth.service.SocialLoginAttemptService;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.IdentityVerificationService;
import com.domeet.backend.domain.auth.service.SignupService.Outcome;
import com.domeet.backend.domain.auth.service.SignupService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedSignupToken;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.exception.GlobalExceptionHandler;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.CannotCreateTransactionException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthErrorHandlingTests {

	private static final String LOGIN = "/api/v1/auth/social-logins";
	private static final String TERMS = "/api/v1/auth/signup/terms-consents";
	private static final String IDENTITY = "/api/v1/auth/signup/identity-verifications";
	private static final String CONFIRM = IDENTITY + "/00000000-0000-0000-0000-000000000001/confirm";
	private static final String VALID_CONSENTS = """
			{"consents":[{"id":"service","version":"draft-1"},{"id":"privacy","version":"draft-1"}]}
			""";
	private final SocialLoginUserLookup users = mock(SocialLoginUserLookup.class);
	private final SignupTokenIssuer tokens = mock(SignupTokenIssuer.class);
	private final SignupService terms = mock(SignupService.class);
	private final IdentityVerificationService identity = mock(IdentityVerificationService.class);
	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		when(tokens.verify("signup-token"))
				.thenReturn(new VerifiedSignupToken(SocialProvider.GOOGLE, "subject", Instant.now().plusSeconds(900)));
		mvc = MockMvcBuilders.standaloneSetup(new AuthController(new AuthService(mock(OAuthClientFactory.class), users, tokens, terms, identity, new TermsService(true), mock(LoginSessionService.class), mock(SocialLoginAttemptService.class), mock(PlatformTransactionManager.class), mock(com.domeet.backend.domain.auth.service.AppleAuthorizationService.class)), mock(SocialLoginAttemptService.class)))
				.setControllerAdvice(new GlobalExceptionHandler()).build();
	}

	@ParameterizedTest
	@EnumSource(Outcome.class)
	void preservesTermsOutcomeStatusAndBody(Outcome outcome) throws Exception {
		when(terms.consent(any(), any(), any())).thenReturn(outcome);
		var result = mvc.perform(signupRequest(TERMS).header(HttpHeaders.AUTHORIZATION, "Bearer signup-token"));
		switch (outcome) {
			case ACCEPTED -> result.andExpect(status().isOk())
					.andExpect(content().string("{\"nextStep\":\"IDENTITY_VERIFICATION\"}"));
			case INVALID_CONSENTS -> result.andExpect(status().isBadRequest())
					.andExpect(content().string("{\"code\":\"INVALID_TERMS_CONSENTS\",\"message\":\"필수 약관 목록 또는 버전이 일치하지 않습니다.\"}"));
			case CONFLICT -> result.andExpect(status().isConflict())
					.andExpect(content().string("{\"code\":\"SIGNUP_STATE_CONFLICT\",\"message\":\"현재 가입 단계에서 처리할 수 없습니다.\"}"));
		}
		result.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
	}

	@ParameterizedTest
	@ValueSource(strings = {TERMS, IDENTITY, CONFIRM})
	void missingSignupTokenKeepsBearerChallenge(String path) throws Exception {
		mvc.perform(signupRequest(path)).andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(content().string("{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}"));
		verifyNoInteractions(terms, identity);
	}

	@ParameterizedTest
	@ValueSource(strings = {TERMS, IDENTITY, CONFIRM})
	void invalidSignupTokenDoesNotExposeVerifierMessage(String path) throws Exception {
		when(tokens.verify("invalid-token")).thenThrow(new BadJwtException("private token details"));
		mvc.perform(signupRequest(path).header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(content().string("{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}"));
		verifyNoInteractions(terms, identity);
	}

	@ParameterizedTest
	@MethodSource("identityFailures")
	void identityFailuresKeepTheirStatusAndCode(RuntimeException failure, int status, String code) throws Exception {
		when(identity.confirm(any(), any(UUID.class))).thenThrow(failure);
		mvc.perform(signupRequest(CONFIRM).header(HttpHeaders.AUTHORIZATION, "Bearer signup-token"))
				.andExpect(status().is(status))
				.andExpect(jsonPath("$.code").value(code))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
	}

	static Stream<Arguments> identityFailures() {
		return Stream.of(
				Arguments.of(new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND), 404, "IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND"),
				Arguments.of(new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_EXPIRED), 409, "IDENTITY_VERIFICATION_ATTEMPT_EXPIRED"),
				Arguments.of(new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT), 409, "SIGNUP_STATE_CONFLICT"),
				Arguments.of(new CustomException(ErrorCode.IDENTITY_VERIFICATION_NOT_COMPLETED), 409, "IDENTITY_VERIFICATION_NOT_COMPLETED"),
				Arguments.of(new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE), 503, "IDENTITY_VERIFICATION_UNAVAILABLE"),
				Arguments.of(new DataAccessResourceFailureException("private SQL and credentials"), 503, "IDENTITY_VERIFICATION_UNAVAILABLE"),
				Arguments.of(new JwtEncodingException("private signing configuration"), 503, "IDENTITY_VERIFICATION_UNAVAILABLE"),
				Arguments.of(new CannotCreateTransactionException("private connection details"), 503, "IDENTITY_VERIFICATION_UNAVAILABLE"),
				Arguments.of(new IllegalStateException("private upstream response"), 500, "INTERNAL_SERVER_ERROR"));
	}

	@ParameterizedTest
	@MethodSource("termsFailures")
	void termsInfrastructureFailuresKeepServiceUnavailable(RuntimeException failure) throws Exception {
		when(terms.consent(any(), any(), any())).thenThrow(failure);
		mvc.perform(signupRequest(TERMS).header(HttpHeaders.AUTHORIZATION, "Bearer signup-token"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().string("{\"code\":\"SIGNUP_TERMS_UNAVAILABLE\",\"message\":\"약관 동의를 처리할 수 없습니다.\"}"));
	}

	static Stream<RuntimeException> termsFailures() {
		return Stream.of(new DataAccessResourceFailureException("private SQL"),
				new CannotCreateTransactionException("private connection details"),
				new JwtEncodingException("private signing configuration"));
	}

	@Test
	void disabledTermsStillFailBeforeTokenVerification() throws Exception {
		MockMvc disabled = MockMvcBuilders.standaloneSetup(new AuthController(new AuthService(mock(OAuthClientFactory.class), users, tokens, terms, identity, new TermsService(false), mock(LoginSessionService.class), mock(SocialLoginAttemptService.class), mock(PlatformTransactionManager.class), mock(com.domeet.backend.domain.auth.service.AppleAuthorizationService.class)), mock(SocialLoginAttemptService.class)))
				.setControllerAdvice(new GlobalExceptionHandler()).build();
		disabled.perform(signupRequest(TERMS)).andExpect(status().isServiceUnavailable())
				.andExpect(content().string("{\"code\":\"SIGNUP_TERMS_UNAVAILABLE\",\"message\":\"약관 동의를 처리할 수 없습니다.\"}"));
		verifyNoInteractions(tokens, terms);
	}

	@ParameterizedTest
	@MethodSource("invalidRequests")
	void mvcErrorsUseTheSharedResponseAndKeepTheirStatus(MockHttpServletRequestBuilder request, int status) throws Exception {
		var result = mvc.perform(request).andExpect(status().is(status))
				.andExpect(content().string("{\"code\":\"HTTP_" + status + "\",\"message\":\"요청을 처리할 수 없습니다.\"}"));
		if (status == 405) {
			result.andExpect(header().string(HttpHeaders.ALLOW, "POST"));
		}
		if (status == 415) {
			result.andExpect(header().string(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE));
		}
	}

	static Stream<Arguments> invalidRequests() {
		return Stream.of(
				Arguments.of(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content("{"), 400),
				Arguments.of(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content("{\"provider\":\"GOOGLE\",\"idToken\":\" \"}"), 400),
				Arguments.of(post(TERMS).contentType(MediaType.APPLICATION_JSON).content("{\"consents\":[]}"), 400),
				Arguments.of(post(TERMS).contentType(MediaType.APPLICATION_JSON).content("{\"consents\":null}"), 400),
				Arguments.of(post(TERMS).contentType(MediaType.APPLICATION_JSON).content("{\"consents\":[null,{\"id\":\"privacy\",\"version\":\"draft-1\"}]}"), 400),
				Arguments.of(post(TERMS).contentType(MediaType.APPLICATION_JSON).content("{\"consents\":[{\"id\":\"service\",\"version\":\" \"},{\"id\":\"privacy\",\"version\":\"draft-1\"}]}"), 400),
				Arguments.of(post(IDENTITY + "/invalid-uuid/confirm"), 400),
				Arguments.of(get(LOGIN), 405),
				Arguments.of(post(LOGIN).contentType(MediaType.APPLICATION_XML).content("<login/>"), 415),
				Arguments.of(get("/not-an-api"), 404));
	}

	private MockHttpServletRequestBuilder signupRequest(String path) {
		var request = post(path);
		return TERMS.equals(path) ? request.contentType(MediaType.APPLICATION_JSON).content(VALID_CONSENTS) : request;
	}
}
