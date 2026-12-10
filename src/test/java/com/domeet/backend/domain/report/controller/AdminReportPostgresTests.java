package com.domeet.backend.domain.report.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
	private static final String MY_REPORT = "/api/v1/users/me/reports/{reportId}";
	private static final String REVIEW = DETAIL + "/reviews";
	private static final String COMPLETE = DETAIL + "/no-action-resolutions";
	private static final String EXTENSION = DETAIL + "/evidence-retention-extensions";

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

	@Test
	void tracksOwnerStatusAndKeepsResolutionPrivate() throws Exception {
		long reporter = createUser();
		long moderator = createUser();
		long admin = createAdmin(moderator, true);
		String memberAuth = authorization(reporter);
		String adminAuth = authorization(moderator);
		long report = createReport(reporter, 1001);

		mvc.perform(get(MY_REPORT, report).header("Authorization", adminAuth)).andExpect(status().isNotFound());
		mvc.perform(post(REVIEW, report).header("Authorization", memberAuth)).andExpect(status().isForbidden());
		mvc.perform(get(MY_REPORT, report).header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECEIVED"));
		mvc.perform(post(COMPLETE, report).header("Authorization", adminAuth)).andExpect(status().isConflict());
		mvc.perform(post(REVIEW, report).header("Authorization", adminAuth)).andExpect(status().isNoContent());
		mvc.perform(get(MY_REPORT, report).header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVIEWING"));
		mvc.perform(post(COMPLETE, report).header("Authorization", adminAuth)).andExpect(status().isNoContent());
		mvc.perform(post(COMPLETE, report).header("Authorization", adminAuth)).andExpect(status().isConflict());
		mvc.perform(get(MY_REPORT, report).header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.resolution").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.assignedAdminId").doesNotHaveJsonPath());
		mvc.perform(get(DETAIL, report).header("Authorization", adminAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.assignedAdminId").value(admin))
				.andExpect(jsonPath("$.resolution").value("NO_ACTION")).andExpect(jsonPath("$.resolvedAt").exists());
		assertThat(jdbc.sql("SELECT action FROM admin_audit_logs WHERE target_id = :report ORDER BY id")
				.param("report", report).query(String.class).list())
				.containsExactly("START_REPORT_REVIEW", "COMPLETE_REPORT_NO_ACTION", "VIEW_REPORT");
		assertThat(createReport(reporter, 1001)).isNotEqualTo(report);
	}

	@Test
	void extendsOnlyLiveEvidenceAndDoesNotShortenOrRepeatTheExtension() throws Exception {
		long user = createUser();
		createAdmin(user, true);
		String auth = authorization(user);
		long report = createReport(user, 1001);
		long retained = createEvidence(report, 1, 5);
		long expired = createEvidence(report, 2, 0);
		long later = createEvidence(report, 3, 60);
		Instant expiresAt = jdbc.sql("SELECT date_trunc('second', statement_timestamp()) + INTERVAL '20 days'")
				.query(Instant.class).single();
		String body = """
				{"basis":"ONGOING_DISPUTE","reason":"분쟁 조사","expiresAt":"%s"}
				""".formatted(expiresAt);
		mvc.perform(post(EXTENSION, report).header("Authorization", auth)
						.contentType("application/json").content(body))
				.andExpect(status().isOk()).andExpect(jsonPath("$.extendedEvidenceCount").value(1));
		mvc.perform(post(EXTENSION, report).header("Authorization", auth)
						.contentType("application/json").content(body)).andExpect(status().isConflict());
		assertThat(jdbc.sql("SELECT id FROM report_evidence WHERE report_id = :report AND retention_reason IS NOT NULL")
				.param("report", report).query(Long.class).list()).containsExactly(retained);
		assertThat(jdbc.sql("SELECT id FROM report_evidence WHERE id IN (:expired,:later) AND expires_at > :until")
				.param("expired", expired).param("later", later)
				.param("until", java.time.OffsetDateTime.ofInstant(expiresAt, java.time.ZoneOffset.UTC))
				.query(Long.class).list()).containsExactly(later);
		assertThat(jdbc.sql("SELECT details->>'reason' FROM admin_audit_logs WHERE target_id = :report")
				.param("report", report).query(String.class).list()).containsExactly("ONGOING_DISPUTE: 분쟁 조사");
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void concurrentReviewStartsAssignAndAuditOnlyOnce() throws Exception {
		long user = createUser();
		try {
			createAdmin(user, true);
			String auth = authorization(user);
			long report = createReport(user, 1001);
			var start = new CountDownLatch(1);
			try (var executor = Executors.newFixedThreadPool(2)) {
				var first = executor.submit(() -> startReviewAfterSignal(start, auth, report));
				var second = executor.submit(() -> startReviewAfterSignal(start, auth, report));
				start.countDown();
				assertThat(java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
						.containsExactlyInAnyOrder(204, 409);
			}
			assertThat(jdbc.sql("SELECT action FROM admin_audit_logs WHERE target_id = :report")
					.param("report", report).query(String.class).list()).containsExactly("START_REPORT_REVIEW");
		} finally {
			jdbc.sql("DELETE FROM admin_audit_logs WHERE admin_id IN (SELECT id FROM admin_accounts WHERE user_id = :user)")
					.param("user", user).update();
			jdbc.sql("DELETE FROM reports WHERE reporter_user_id = :user").param("user", user).update();
			jdbc.sql("DELETE FROM admin_accounts WHERE user_id = :user").param("user", user).update();
			jdbc.sql("DELETE FROM user_sessions WHERE user_id = :user").param("user", user).update();
			jdbc.sql("DELETE FROM users WHERE id = :user").param("user", user).update();
		}
	}

	private int startReviewAfterSignal(CountDownLatch start, String auth, long report) throws Exception {
		if (!start.await(5, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Review start signal timed out");
		}
		return mvc.perform(post(REVIEW, report).header("Authorization", auth)).andReturn().getResponse().getStatus();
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
