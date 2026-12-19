package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.enums.SignupStep;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import jakarta.persistence.EntityManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
class ProductionTermsPostgresTests {

	@TempDir
	static Path directory;

	@DynamicPropertySource
	static void documents(DynamicPropertyRegistry registry) throws Exception {
		Files.writeString(directory.resolve("service.txt"), "Test terms");
		Files.writeString(directory.resolve("privacy-consent.txt"), "Test consent");
		Files.writeString(directory.resolve("privacy-policy.txt"), "Test policy");
		registry.add("DOMEET_TERMS_DIRECTORY", directory::toString);
	}

	@Autowired SignupService signup;
	@Autowired TermsService terms;
	@Autowired JdbcClient jdbc;
	@Autowired EntityManager entityManager;

	@Test
	void outdatedConsentBlocksCompletionAndRenewalPreservesProgress() {
		String subject = UUID.randomUUID().toString();
		var versions = terms.getRequiredTerms();
		assertEquals(SignupService.Outcome.ACCEPTED, signup.consent(SocialProvider.GOOGLE, subject, versions));
		long userId = jdbc.sql("SELECT user_id FROM social_accounts WHERE provider_user_id = :subject")
				.param("subject", subject).query(Long.class).single();
		jdbc.sql("""
				UPDATE signup_progress SET step = 'INTERESTS',
				    draft_data = jsonb_set(jsonb_set(draft_data, '{terms}',
				    '{"service":"draft-1","privacy":"draft-1"}'::jsonb), '{profile}', '{"nickname":"Tester"}'::jsonb)
				WHERE user_id = :id
				""").param("id", userId).update();
		entityManager.clear();
		assertEquals(SignupStep.TERMS, signup.resumeStep(userId).orElseThrow());
		var token = new SignupTokenIssuer.VerifiedSignupToken(SocialProvider.GOOGLE, subject, Instant.now().plusSeconds(600));
		assertEquals(ErrorCode.SIGNUP_STATE_CONFLICT,
				assertThrows(CustomException.class, () -> signup.complete(token, List.of((short) 1))).getErrorCode());
		assertEquals(SignupService.Outcome.ACCEPTED, signup.consent(SocialProvider.GOOGLE, subject, versions));
		entityManager.flush();
		assertEquals(SignupStep.INTERESTS, signup.resumeStep(userId).orElseThrow());
		assertEquals("Tester", jdbc.sql("SELECT draft_data->'profile'->>'nickname' FROM signup_progress WHERE user_id = :id")
				.param("id", userId).query(String.class).single());
		assertEquals(versions.getFirst().version(), jdbc.sql("SELECT draft_data->'terms'->>'service' FROM signup_progress WHERE user_id = :id")
				.param("id", userId).query(String.class).single());
	}
}
