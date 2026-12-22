package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.dto.AuthRequest;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.enums.SignupStep;
import com.domeet.backend.domain.terms.service.TermsService.Term;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"DOMEET_SIGNUP_TOKEN_SECRET=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
		"DOMEET_ACCESS_TOKEN_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
@AutoConfigureMockMvc
class SignupCompletionPostgresTests {

	@Autowired
	private SignupService signup;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private AuthService auth;

	@Autowired
	private SignupTokenIssuer tokens;

	@Autowired
	private MockMvc mvc;

	@MockitoSpyBean
	private LoginSessionService sessions;

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void savesProfileForResumeAndAppliesOneCompletion(boolean issueSession) throws Exception {
		String subject = UUID.randomUUID().toString();
		String region = subject.substring(0, 20);
		short interest = 32767;
		assertEquals(SignupService.Outcome.ACCEPTED, signup.consent(SocialProvider.GOOGLE, subject,
				List.of(new Term("service", "draft-1"), new Term("privacy", "draft-1"))));
		long userId = jdbc.sql("SELECT user_id FROM social_accounts WHERE provider_user_id = :subject")
				.param("subject", subject).query(Long.class).single();
		try {
			jdbc.sql("UPDATE signup_progress SET step = 'PROFILE' WHERE user_id = :id").param("id", userId).update();
			jdbc.sql("""
					UPDATE users SET birth_year = 1990, verified_identity_key = :subject, verified_at = now()
					WHERE id = :id
					""").param("subject", subject).param("id", userId).update();
			jdbc.sql("INSERT INTO regions (code, name, level, is_active) VALUES (:code, 'Test', 'EUPMYEONDONG', true)")
					.param("code", region).update();
			jdbc.sql("INSERT INTO interests (id, name, display_order, is_active) VALUES (:id, 'Test', 1, true)")
					.param("id", interest).update();

			var token = new SignupTokenIssuer.VerifiedSignupToken(SocialProvider.GOOGLE, subject, Instant.now().plusSeconds(900));
			var bytes = new ByteArrayOutputStream();
			ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "PNG", bytes);
			var photoId = signup.uploadPhoto(token, new MockMultipartFile("photo", bytes.toByteArray()));
			signup.saveProfile(token, new SignupService.ProfileDraft(photoId, "Tester", "FEMALE", region, null));
			assertEquals(SignupStep.INTERESTS, signup.resumeStep(userId).orElseThrow());
			assertEquals(ErrorCode.INVALID_REQUEST, assertThrows(CustomException.class,
					() -> signup.complete(token, List.of(interest, interest))).getErrorCode());
			assertEquals(ErrorCode.INVALID_REQUEST, assertThrows(CustomException.class,
					() -> signup.complete(token, List.of((short) 32766))).getErrorCode());

			assertEquals(ErrorCode.INVALID_SIGNUP_TOKEN, assertThrows(CustomException.class,
					() -> signup.complete(new SignupTokenIssuer.VerifiedSignupToken(SocialProvider.GOOGLE, subject, Instant.EPOCH),
							List.of(interest))).getErrorCode());

			String authorization = "Bearer " + tokens.issue(SocialProvider.GOOGLE, subject);
			var request = new AuthRequest.CompleteSignup(List.of(interest), issueSession);
			if (issueSession) {
				doThrow(new JwtEncodingException("Simulated token issuance failure")).doCallRealMethod().when(sessions).issue(userId);
				assertEquals(ErrorCode.SIGNUP_COMPLETION_UNAVAILABLE, assertThrows(CustomException.class,
						() -> auth.completeSignup(authorization, request)).getErrorCode());
				assertEquals(SignupStep.INTERESTS, signup.resumeStep(userId).orElseThrow());
				assertEquals("PENDING", jdbc.sql("SELECT status FROM users WHERE id = :id")
						.param("id", userId).query(String.class).single());
				assertEquals(0, jdbc.sql("SELECT count(*) FROM user_profiles WHERE user_id = :id")
						.param("id", userId).query(Integer.class).single());
			}

			try (var executor = Executors.newFixedThreadPool(2)) {
				var first = executor.submit(() -> auth.completeSignup(authorization, request));
				var second = executor.submit(() -> auth.completeSignup(authorization, request));
				var results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
				var issued = results.stream().filter(result -> result.accessToken() != null).toList();
				assertEquals(issueSession ? 1 : 0, issued.size());
				for (var result : results) {
					assertEquals("SIGNUP_COMPLETED", result.result());
				}
				if (issueSession) {
					var result = issued.getFirst();
					assertNotNull(result.refreshToken());
					assertEquals(userId, sessions.requireActiveMember("Bearer " + result.accessToken()));
					assertEquals(userId, sessions.requireActiveMember("Bearer " + sessions.refresh(result.refreshToken()).accessToken()));
				}
			}
			var replay = auth.completeSignup(authorization, new AuthRequest.CompleteSignup(List.of(interest), true));
			assertNull(replay.accessToken());
			assertNull(replay.refreshToken());
			assertNull(replay.accessTokenExpiresIn());
			mvc.perform(post("/api/v1/auth/signup/completions")
					.header("Authorization", authorization).contentType("application/json")
					.content("{\"interestIds\":[" + interest + "]}"))
					.andExpect(status().isOk())
					.andExpect(header().string("Cache-Control", "no-store"))
					.andExpect(jsonPath("$.result").value("SIGNUP_COMPLETED"))
					.andExpect(jsonPath("$.accessToken").doesNotExist())
					.andExpect(jsonPath("$.refreshToken").doesNotExist());
			assertEquals(issueSession ? 1 : 0, jdbc.sql("SELECT count(*) FROM user_sessions WHERE user_id = :id")
					.param("id", userId).query(Integer.class).single());
			assertEquals("ACTIVE", jdbc.sql("SELECT status FROM users WHERE id = :id")
					.param("id", userId).query(String.class).single());
			assertEquals(1, jdbc.sql("SELECT count(*) FROM user_interests WHERE user_id = :id")
					.param("id", userId).query(Integer.class).single());
			assertEquals("Tester", jdbc.sql("SELECT nickname FROM user_profiles WHERE user_id = :id")
					.param("id", userId).query(String.class).single());
		} finally {
			for (String table : List.of("user_sessions", "user_interests", "user_profiles", "signup_progress", "social_accounts")) {
				jdbc.sql("DELETE FROM " + table + " WHERE user_id = :id").param("id", userId).update();
			}
			jdbc.sql("DELETE FROM users WHERE id = :id").param("id", userId).update();
			jdbc.sql("DELETE FROM interests WHERE id = :id").param("id", interest).update();
			jdbc.sql("DELETE FROM regions WHERE code = :code").param("code", region).update();
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class PhotoConfiguration {

		@Bean
		DynamicPropertyRegistrar photoStorage() throws java.io.IOException {
			var directory = java.nio.file.Files.createTempDirectory("domeet-signup-test-");
			return registry -> registry.add("domeet.signup.photo-directory", directory::toString);
		}
	}
}

