package com.domeet.backend.domain.admin.controller;

import com.domeet.backend.domain.admin.service.TemporaryRestrictionService;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TemporaryRestrictionPostgresTests {
	private static final String START = "/api/v1/admin/users/{userId}/temporary-restrictions";
	private static final String RELEASE = START + "/{restrictionId}/releases";
	private static final String OWN_STATUS = "/api/v1/users/me/temporary-restriction";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcClient jdbc;
	@Autowired
	private LoginSessionService sessions;
	@Autowired
	private TemporaryRestrictionService restrictions;

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@Test
	void restrictsAnExistingSessionAndRestoresItAfterManualRelease() throws Exception {
		String admin = operatorAuthorization();
		long member = createUser();
		String memberAuth = authorization(member);
		String request = "{\"reason\":\"조사 필요\",\"days\":7}";
		mvc.perform(post(START, member).header("Authorization", memberAuth)
				.contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
		mvc.perform(post(START, member).header("Authorization", admin)
				.contentType(MediaType.APPLICATION_JSON).content(request.replace("7", "8")))
				.andExpect(status().isBadRequest());
		long id = start(admin, member, request);
		mvc.perform(post(START, member).header("Authorization", admin)
				.contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isConflict());

		mvc.perform(get("/api/v1/notifications").header("Authorization", memberAuth))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_TEMPORARILY_RESTRICTED"));
		mvc.perform(get(OWN_STATUS).header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.restricted").value(true))
				.andExpect(jsonPath("$.startsAt").exists()).andExpect(jsonPath("$.endsAt").exists())
				.andExpect(jsonPath("$.reason").doesNotHaveJsonPath());
		mvc.perform(post(RELEASE, member, id).header("Authorization", admin)
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"조사 종료\"}"))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/notifications").header("Authorization", memberAuth)).andExpect(status().isOk());
		assertThat(jdbc.sql("SELECT action FROM admin_audit_logs WHERE target_type = 'USER_SANCTION' AND target_id = :id ORDER BY id")
				.param("id", id).query(String.class).list())
				.containsExactly("START_TEMP_RESTRICTION", "RELEASE_TEMP_RESTRICTION");
	}

	@Test
	void restoresAccessAtExpiryBeforeTheScheduledJobRecordsTheTransition() throws Exception {
		String admin = operatorAuthorization();
		long member = createUser();
		String memberAuth = authorization(member);
		long id = start(admin, member, "{\"reason\":\"조사 필요\",\"days\":1}");
		jdbc.sql("""
				UPDATE user_sanctions SET starts_at = statement_timestamp() - INTERVAL '1 day',
					ends_at = statement_timestamp() WHERE id = :id
				""").param("id", id).update();
		mvc.perform(get(OWN_STATUS).header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.restricted").value(false));
		mvc.perform(get("/api/v1/notifications").header("Authorization", memberAuth)).andExpect(status().isOk());
		restrictions.expire();
		assertThat(jdbc.sql("SELECT status FROM user_sanctions WHERE id = :id AND released_at = ends_at")
				.param("id", id).query(String.class).single()).isEqualTo("EXPIRED");
		assertThat(start(admin, member, "{\"reason\":\"새 조사\",\"days\":1}")).isNotEqualTo(id);
	}

	private long start(String admin, long member, String body) throws Exception {
		var response = mvc.perform(post(START, member).header("Authorization", admin)
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andReturn().getResponse();
		return JsonMapper.shared().readTree(response.getContentAsString()).path("id").asLong();
	}

	private String operatorAuthorization() {
		long user = createUser();
		jdbc.sql("INSERT INTO admin_accounts (user_id, role, is_active) VALUES (:id, 'ADMIN', true)")
				.param("id", user).update();
		return authorization(user);
	}

	private long createUser() {
		return jdbc.sql("INSERT INTO users (status) VALUES ('ACTIVE') RETURNING id").query(Long.class).single();
	}

	private String authorization(long user) {
		return "Bearer " + sessions.issue(user).accessToken();
	}
}
