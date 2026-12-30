package com.domeet.backend.domain.user.controller;

import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerificationChannel;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.service.IdentityVerificationService;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import com.domeet.backend.domain.user.dto.WebWithdrawalResponse.Start;
import com.domeet.backend.domain.user.dto.WebWithdrawalResponse.Verified;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "DOMEET_IDENTITY_HMAC_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Transactional
class WebWithdrawalPostgresTests {
	private static final String PATH = "/api/v1/account-deletion/";
	@Autowired private MockMvc mvc;
	@Autowired private JdbcClient jdbc;
	@Autowired private IdentityVerificationService identity;
	@MockitoBean private PortOneClient portOne;
	@MockitoBean private DatabaseClock clock;
	private final MockHttpSession browser = new MockHttpSession();
	private final JsonMapper json = JsonMapper.builder().build();

	@BeforeEach
	void configure() {
		when(clock.statementTime()).thenReturn(Instant.now());
		when(portOne.isLive()).thenReturn(true);
		when(portOne.verificationChannel()).thenReturn(Optional.of(new VerificationChannel("store", "channel")));
	}

	@Test
	void onlyVerifiedBrowserWithFreshConfirmationCanWithdrawOnce() throws Exception {
		var attempt = start();
		var id = attempt.identityVerificationId();
		when(portOne.findVerifiedFields(id)).thenReturn(Optional.of(new VerifiedFields("1999-01-01", id.toString())));
		String key = identity.verifiedIdentityKey(id);
		long member = createMember(key);
		mvc.perform(step("confirm", attempt.token())).andExpect(status().isBadRequest());
		mvc.perform(step("verify", attempt.token()).session(new MockHttpSession())).andExpect(status().isBadRequest());
		var approval = verify(attempt);
		assertThat(state(member)).isEqualTo("ACTIVE");
		mvc.perform(step("verify", attempt.token())).andExpect(status().isBadRequest());
		mvc.perform(step("confirm", UUID.randomUUID())).andExpect(status().isBadRequest());
		mvc.perform(step("confirm", approval.token()).session(new MockHttpSession())).andExpect(status().isBadRequest());
		mvc.perform(step("confirm", approval.token())).andExpect(status().isNoContent());
		assertThat(state(member)).isEqualTo("WITHDRAWN");
		mvc.perform(step("confirm", approval.token())).andExpect(status().isBadRequest());
	}

	@Test
	void olderAttemptCannotWithdrawNewAccountWithSameIdentity() throws Exception {
		var attempt = start();
		var id = attempt.identityVerificationId();
		when(portOne.findVerifiedFields(id)).thenReturn(Optional.of(new VerifiedFields("1999-01-01", id.toString())));
		var key = identity.verifiedIdentityKey(id);
		long original = createMember(key);
		var approval = verify(attempt);
		jdbc.sql("UPDATE users SET status='WITHDRAWN', verified_identity_key=NULL WHERE id=?").param(original).update();
		long replacement = createMember(key);
		mvc.perform(step("confirm", approval.token())).andExpect(status().isConflict());
		assertThat(state(replacement)).isEqualTo("ACTIVE");
	}

	@Test
	void cancelledOrMissingIdentityCannotAuthorizeWithdrawal() throws Exception {
		var attempt = start();
		when(portOne.findVerifiedFields(attempt.identityVerificationId())).thenReturn(Optional.empty())
				.thenReturn(Optional.of(new VerifiedFields("1999-01-01", null)));
		mvc.perform(step("verify", attempt.token())).andExpect(status().isConflict());
		mvc.perform(step("verify", attempt.token())).andExpect(status().isUnprocessableContent());
		mvc.perform(step("confirm", attempt.token())).andExpect(status().isBadRequest());
	}

	@Test
	void publicPageIsAccessibleWithoutCredentials() throws Exception {
		var page = mvc.perform(get("/account-deletion.html")).andExpect(status().isOk()).andReturn().getResponse();
		assertThat(page.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).contains("두밋 계정 영구 삭제");
		mvc.perform(get("/account-deletion.js")).andExpect(status().isOk());
		mvc.perform(post(PATH + "start")).andExpect(status().isBadRequest());
	}

	@Test
	void approvalExpiresEvenIfSessionIsStillOpen() throws Exception {
		Instant now = Instant.now();
		when(clock.statementTime()).thenReturn(now);
		var attempt = start();
		var id = attempt.identityVerificationId();
		when(portOne.findVerifiedFields(id)).thenReturn(Optional.of(new VerifiedFields("1999-01-01", id.toString())));
		long member = createMember(identity.verifiedIdentityKey(id));
		var approval = verify(attempt);
		when(clock.statementTime()).thenReturn(now.plusSeconds(900));
		mvc.perform(step("confirm", approval.token())).andExpect(status().isConflict());
		assertThat(state(member)).isEqualTo("ACTIVE");
	}

	@Test
	void testChannelCannotInitiateDeletion() throws Exception {
		when(portOne.isLive()).thenReturn(false);
		mvc.perform(post(PATH + "start").header("X-Withdrawal-Step", "start")).andExpect(status().isServiceUnavailable());
	}

	private long createMember(String key) {
		return jdbc.sql("INSERT INTO users(status,birth_year,verified_identity_key,verified_at) VALUES ('ACTIVE',1999,?,now()) RETURNING id")
				.param(key).query(Long.class).single();
	}

	private String state(long member) {
		return jdbc.sql("SELECT status FROM users WHERE id=?").param(member).query(String.class).single();
	}

	private Start start() throws Exception {
		var response = mvc.perform(post(PATH + "start").session(browser).header("X-Withdrawal-Step", "start"))
				.andExpect(status().isOk()).andReturn().getResponse();
		return json.readValue(response.getContentAsByteArray(), Start.class);
	}

	private Verified verify(Start attempt) throws Exception {
		var response = mvc.perform(step("verify", attempt.token())).andExpect(status().isOk()).andReturn().getResponse();
		return json.readValue(response.getContentAsByteArray(), Verified.class);
	}

	private MockHttpServletRequestBuilder step(String path, UUID token) {
		return post(PATH + path).session(browser).header("X-Withdrawal-Step", token.toString());
	}
}
