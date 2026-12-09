package com.domeet.backend.domain.terms.controller;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.domain.user.repository.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"DOMEET_DRAFT_TERMS_ENABLED=true",
		// 테스트 전용 32바이트 서명 키이며 실제 환경에서는 사용하지 않는다.
		"DOMEET_SIGNUP_TOKEN_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
@AutoConfigureMockMvc
@Transactional
class TermsSignupPostgresTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private SignupTokenIssuer tokens;

	@Autowired
	private UserRepository users;

	@Autowired
	private JdbcClient jdbc;

	private final JsonMapper json = JsonMapper.shared();

	@Test
	void readingCatalogDoesNotCreateUserAndPublishedVersionsCanBeConsentedTo() throws Exception {
		long userCount = users.count();
		List<Map<String, String>> consents = publishedConsents();
		assertEquals(userCount, users.count());
		String subject = UUID.randomUUID().toString();

		mvc.perform(post("/api/v1/auth/signup/terms-consents")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(SocialProvider.GOOGLE, subject))
				.contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(Map.of("consents", consents))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nextStep").value("IDENTITY_VERIFICATION"));

		var stored = jdbc.sql("""
				SELECT p.draft_data -> 'terms' ->> 'service' AS service,
				       p.draft_data -> 'terms' ->> 'privacy' AS privacy
				FROM signup_progress p JOIN social_accounts a ON a.user_id = p.user_id
				WHERE a.provider = 'GOOGLE' AND a.provider_user_id = :subject
				""").param("subject", subject).query().singleRow();
		for (var consent : consents) {
			assertEquals(consent.get("version"), stored.get(consent.get("id")));
		}
	}

	@Test
	void tamperedCatalogVersionDoesNotCreateAnAccount() throws Exception {
		var consents = publishedConsents().stream()
				.map(term -> Map.of("id", term.get("id"), "version", "stale"))
				.toList();
		long userCount = users.count();
		String subject = UUID.randomUUID().toString();

		mvc.perform(post("/api/v1/auth/signup/terms-consents")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(SocialProvider.GOOGLE, subject))
				.contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(Map.of("consents", consents))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_TERMS_CONSENTS"));
		assertEquals(userCount, users.count());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM social_accounts WHERE provider_user_id = :subject")
				.param("subject", subject).query(Integer.class).single());
	}

	private List<Map<String, String>> publishedConsents() throws Exception {
		String body = mvc.perform(get("/api/v1/terms")).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JsonNode terms = json.readTree(body).path("terms");
		return StreamSupport.stream(terms.spliterator(), false)
				.map(term -> Map.of("id", term.path("id").asString(), "version", term.path("version").asString()))
				.toList();
	}
}
