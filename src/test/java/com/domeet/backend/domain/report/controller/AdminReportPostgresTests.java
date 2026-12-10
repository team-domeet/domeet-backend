package com.domeet.backend.domain.report.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminReportPostgresTests {
	private static final String REPORTS = "/api/v1/admin/reports";
	private static final String DETAIL = REPORTS + "/{reportId}";
	private static final String IMAGE = DETAIL + "/evidence/{evidenceId}/images/{position}";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcClient jdbc;
	@Autowired
	private LoginSessionService sessions;

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@Test
	void rejectsUnauthenticatedMembersAndInactiveOperatorsBeforeCheckingReportIds() throws Exception {
		long user = createUser();
		String auth = authorization(user);
		mvc.perform(get(REPORTS)).andExpect(status().isUnauthorized());
		mvc.perform(get(DETAIL, 1).header("Authorization", auth)).andExpect(status().isForbidden());
		createAdmin(user, false);
		mvc.perform(get(IMAGE, 1, 1, 1).header("Authorization", auth)).andExpect(status().isForbidden());
		assertThat(jdbc.sql("SELECT action FROM admin_audit_logs WHERE admin_id IN (SELECT id FROM admin_accounts WHERE user_id = :id)")
				.param("id", user).query(String.class).list()).isEmpty();
	}

	@Test
	void readsOnlyRetainedEvidenceWithoutOriginalMessageAndAuditsSuccessfulAccess() throws Exception {
		long user = createUser();
		long admin = createAdmin(user, true);
		String auth = authorization(user);
		long report = createReport(user, 1001);
		long otherReport = createReport(user, 1002);
		long retained = createEvidence(report, 1, 5);
		long expired = createEvidence(report, 2, 0);
		long otherEvidence = createEvidence(otherReport, 1, 5);

		mvc.perform(get(REPORTS).header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(otherReport));
		mvc.perform(get(REPORTS).param("beforeId", Long.toString(otherReport)).header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(report));
		mvc.perform(get(DETAIL, report).header("Authorization", auth))
				.andExpect(result -> assertThat(result.getResolvedException()).isNull())
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.evidence.length()").value(1))
				.andExpect(jsonPath("$.evidence[0].content").value("captured"))
				.andExpect(jsonPath("$.evidence[0].sentAt").exists())
				.andExpect(jsonPath("$.evidence[0].imageCount").value(1));
		mvc.perform(get(IMAGE, report, retained, 1).header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(content().bytes(new byte[]{1, 2, 3}));
		mvc.perform(get(IMAGE, report, expired, 1).header("Authorization", auth))
				.andExpect(status().isNotFound());
		mvc.perform(get(IMAGE, report, otherEvidence, 1).header("Authorization", auth))
				.andExpect(status().isNotFound());
		assertThat(jdbc.sql("SELECT action FROM admin_audit_logs WHERE admin_id = :id AND target_id = :report ORDER BY id")
				.param("id", admin).param("report", report).query(String.class).list())
				.containsExactly("VIEW_REPORT", "VIEW_EVIDENCE_IMAGE");
		assertThat(jdbc.sql("""
				SELECT CAST(details->>'evidenceId' AS bigint) FROM admin_audit_logs
				WHERE admin_id = :id AND action = 'VIEW_EVIDENCE_IMAGE'
				""").param("id", admin).query(Long.class).single()).isEqualTo(retained);
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}

	private long createUser() {
		return jdbc.sql("INSERT INTO users (status) VALUES ('ACTIVE') RETURNING id").query(Long.class).single();
	}

	private long createAdmin(long userId, boolean active) {
		return jdbc.sql("INSERT INTO admin_accounts (user_id, role, is_active) VALUES (:id, 'ADMIN', :active) RETURNING id")
				.param("id", userId).param("active", active).query(Long.class).single();
	}

	private long createReport(long userId, long targetId) {
		return jdbc.sql("""
				INSERT INTO reports (reporter_user_id, target_type, target_id, reason, status, created_at, expires_at)
				VALUES (:user, 'MESSAGE', :target, 'SPAM', 'RECEIVED', statement_timestamp(),
					statement_timestamp() + INTERVAL '365 days')
				RETURNING id
				""").param("user", userId).param("target", targetId).query(Long.class).single();
	}

	private long createEvidence(long reportId, int sequence, int daysUntilExpiry) {
		long evidenceId = jdbc.sql("""
				INSERT INTO report_evidence (report_id, evidence_type, snapshot_data, sequence_no, created_at, expires_at)
				VALUES (:report, 'CHAT_MESSAGE',
					jsonb_build_object('messageId', 1001, 'content', 'captured', 'createdAt', statement_timestamp(),
						'deleted', false, 'target', true),
					:sequence, statement_timestamp(), statement_timestamp() + :days * INTERVAL '1 day')
				RETURNING id
				""").param("report", reportId).param("sequence", sequence).param("days", daysUntilExpiry)
				.query(Long.class).single();
		jdbc.sql("INSERT INTO report_evidence_images (evidence_id, display_order, data) VALUES (:id, 1, :data)")
				.param("id", evidenceId).param("data", new byte[]{1, 2, 3}).update();
		return evidenceId;
	}
}
