package com.domeet.backend.domain.auth.controller;

import org.springframework.transaction.PlatformTransactionManager;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.client.oauth.OAuthClientFactory;
import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerificationChannel;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.service.AuthService;
import com.domeet.backend.domain.auth.service.SocialLoginAttemptService;
import com.domeet.backend.domain.auth.service.SocialAccountLinkService;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.IdentityVerificationService;
import com.domeet.backend.domain.auth.service.SignupService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.domain.auth.service.SocialLoginUserLookup;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.global.exception.GlobalExceptionHandler;
import com.nimbusds.jwt.SignedJWT;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "DOMEET_IDENTITY_HMAC_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@Transactional
class SignupIdentityVerificationPostgresTests {

	private static final String PATH = "/api/v1/auth/signup/identity-verifications";
	private final SignupTokenIssuer tokens = new SignupTokenIssuer(Base64.getEncoder().encodeToString(new byte[32]));
	@MockitoBean
	private PortOneClient portOne;

	@Autowired
	private IdentityVerificationService service;

	@Autowired
	private EntityManager entities;

	@Autowired
	private JdbcClient jdbc;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		when(portOne.verificationChannel()).thenReturn(Optional.of(new VerificationChannel("test-store", "test-channel")));
		mvc = MockMvcBuilders.standaloneSetup(new AuthController(new AuthService(mock(OAuthClientFactory.class),
				mock(SocialLoginUserLookup.class), tokens, mock(SignupService.class), service, new TermsService(false), mock(LoginSessionService.class), mock(SocialLoginAttemptService.class), mock(PlatformTransactionManager.class)), mock(SocialLoginAttemptService.class), mock(SocialAccountLinkService.class)))
				.setControllerAdvice(new GlobalExceptionHandler()).build();
	}

	@Test
	void rejectsMissingTokenAndSignupWithoutCompletedTerms() throws Exception {
		mvc.perform(post(PATH)).andExpect(status().isUnauthorized());
		start(tokens.issue(SocialProvider.GOOGLE, UUID.randomUUID().toString())).andExpect(status().isConflict());
	}

	@Test
	void expirationMatchesSignupTokenAndOtherUsersCannotConfirm() throws Exception {
		String owner = createSignup();
		String other = createSignup();
		var body = startAttempt(owner);
		Instant tokenExpiry = SignedJWT.parse(owner).getJWTClaimsSet().getExpirationTime().toInstant();
		assertEquals(tokenExpiry, Instant.parse(body.get("expiresAt").asString()));
		assertEquals("test-store", body.get("storeId").asString());
		assertEquals("test-channel", body.get("channelKey").asString());

		confirm(other, UUID.fromString(body.get("identityVerificationId").asString()))
				.andExpect(status().isNotFound());
	}

	@Test
	void incompleteResultDoesNotConfirmAndVerifiedResultIsReused() throws Exception {
		String token = createSignup();
		UUID id = UUID.fromString(startAttempt(token).get("identityVerificationId").asString());
		when(portOne.findVerifiedFields(id)).thenReturn(Optional.empty())
				.thenReturn(Optional.of(new VerifiedFields("2000-01-01", null)))
				.thenReturn(Optional.of(new VerifiedFields("2000-01-01", "test-ci-" + id)));
		confirm(token, id).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDENTITY_VERIFICATION_NOT_COMPLETED"));
		assertEquals(0, jdbc.sql("""
				SELECT count(*) FROM signup_identity_verification_attempts WHERE id = :id AND confirmed_at IS NOT NULL
				""").param("id", id).query(Integer.class).single());

		confirm(token, id).andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("IDENTITY_CI_MISSING"));

		for (int retry = 0; retry < 2; retry++) {
			confirm(token, id).andExpect(status().isOk())
					.andExpect(jsonPath("$.status").value("VERIFIED"))
					.andExpect(jsonPath("$.birthDateAvailable").value(true))
					.andExpect(jsonPath("$.ciAvailable").value(true))
					.andExpect(jsonPath("$.nextStep").value("PROFILE"))
					.andExpect(jsonPath("$.birthDate").doesNotExist())
					.andExpect(jsonPath("$.ci").doesNotExist());
		}
		verify(portOne, times(3)).findVerifiedFields(id);
		assertEquals("PROFILE", jdbc.sql("""
				SELECT p.step FROM signup_progress p
				JOIN signup_identity_verification_attempts a ON a.user_id = p.user_id WHERE a.id = :id
				""").param("id", id).query(String.class).single());
	}

	@Test
	void duplicateIdentityOnlyRevealsLinkedProviderNamesAfterVerification() throws Exception {
		String existing = createSignup();
		String duplicate = createSignup();
		UUID first = UUID.fromString(startAttempt(existing).get("identityVerificationId").asString());
		UUID second = UUID.fromString(startAttempt(duplicate).get("identityVerificationId").asString());
		var fields = Optional.of(new VerifiedFields("2000-01-01", "duplicate-ci-" + first));
		when(portOne.findVerifiedFields(first)).thenReturn(fields);
		when(portOne.findVerifiedFields(second)).thenReturn(fields);
		confirm(existing, first).andExpect(status().isOk());
		jdbc.sql("""
				INSERT INTO social_accounts (user_id,provider,provider_user_id)
				SELECT user_id,'KAKAO',:subject FROM signup_identity_verification_attempts WHERE id=:id
				""").param("id", first).param("subject", UUID.randomUUID().toString()).update();
		confirm(duplicate, second).andExpect(status().isConflict())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.code").value("SIGNUP_IDENTITY_DUPLICATE"))
				.andExpect(jsonPath("$.message").value("이미 가입한 계정이 있습니다. Google·카카오 계정으로 로그인해 주세요."))
				.andExpect(jsonPath("$.ci").doesNotExist())
				.andExpect(jsonPath("$.userId").doesNotExist());
	}

	@Test
	void expiredAttemptCannotBeConfirmed() throws Exception {
		String token = createSignup();
		UUID id = UUID.fromString(startAttempt(token).get("identityVerificationId").asString());
		jdbc.sql("""
				UPDATE signup_identity_verification_attempts
				SET created_at = CURRENT_TIMESTAMP - INTERVAL '2 minutes',
				    expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute'
				WHERE id = :id
				""").param("id", id).update();
		entities.clear();
		confirm(token, id).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDENTITY_VERIFICATION_ATTEMPT_EXPIRED"));
		verify(portOne, times(0)).findVerifiedFields(id);
	}

	private String createSignup() {
		String subject = UUID.randomUUID().toString();
		jdbc.sql("""
				WITH member AS (INSERT INTO users (status) VALUES ('PENDING') RETURNING id),
				account AS (
					INSERT INTO social_accounts (user_id, provider, provider_user_id)
					SELECT id, 'GOOGLE', :subject FROM member
				)
				INSERT INTO signup_progress (user_id, step, draft_data, updated_at, expires_at)
				SELECT id, 'IDENTITY_VERIFICATION', '{}'::jsonb, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days'
				FROM member
				""").param("subject", subject).update();
		return tokens.issue(SocialProvider.GOOGLE, subject);
	}

	private JsonNode startAttempt(String token) throws Exception {
		return JsonMapper.shared().readTree(start(token).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString());
	}

	private ResultActions start(String token) throws Exception {
		return mvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions confirm(String token, UUID id) throws Exception {
		return mvc.perform(post(PATH + "/{id}/confirm", id).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}
}
