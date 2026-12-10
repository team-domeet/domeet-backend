package com.domeet.backend.domain.report.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import tools.jackson.databind.json.JsonMapper;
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
	@TempDir
	static Path photoDirectory;
	private static final String REPORTS = "/api/v1/admin/reports";
	private static final String DETAIL = REPORTS + "/{reportId}";
	private static final String IMAGE = DETAIL + "/evidence/{evidenceId}/images/{position}";
	private static final String MY_REPORT = "/api/v1/users/me/reports/{reportId}";
	private static final String REVIEW = DETAIL + "/reviews";
	private static final String COMPLETE = DETAIL + "/no-action-resolutions";
	private static final String EXTENSION = DETAIL + "/evidence-retention-extensions";
	private static final String SANCTION = DETAIL + "/sanctions";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcClient jdbc;
	@Autowired
	private LoginSessionService sessions;

	@Test
	void reportDecisionSanctionsTheCapturedSenderAndOnlyExposesStatusToTheReporter() throws Exception {
		long reporter = createUser();
		long sender = createUser();
		long moderator = createUser();
		createAdmin(moderator, true);
		String operator = authorization(moderator);
		String reporterAuth = authorization(reporter);
		long report = createReport(reporter, 1001);
		long evidence = createEvidence(report, 1, 30);
		jdbc.sql("""
				UPDATE report_evidence SET snapshot_data = snapshot_data ||
					jsonb_build_object('senderUserId', CAST(:sender AS bigint)) WHERE id = :id
				""").param("sender", sender).param("id", evidence).update();
		String warning = "{\"type\":\"WARNING\",\"reason\":\"커뮤니티 규칙 위반\"}";
		mvc.perform(post(SANCTION, report).header("Authorization", reporterAuth)
				.contentType("application/json").content(warning)).andExpect(status().isForbidden());
		mvc.perform(post(SANCTION, report).header("Authorization", operator)
				.contentType("application/json").content(warning)).andExpect(status().isConflict());
		mvc.perform(post(REVIEW, report).header("Authorization", operator)).andExpect(status().isNoContent());
		var result = mvc.perform(post(SANCTION, report).header("Authorization", operator)
				.contentType("application/json").content(warning)).andExpect(status().isCreated()).andReturn();
		long sanctionId = JsonMapper.shared().readTree(result.getResponse().getContentAsString()).path("id").asLong();
		mvc.perform(post(SANCTION, report).header("Authorization", operator)
				.contentType("application/json").content(warning)).andExpect(status().isConflict());
		assertThat(jdbc.sql("SELECT user_id FROM user_sanctions WHERE report_id = :report")
				.param("report", report).query(Long.class).list()).containsExactly(sender);
		mvc.perform(get(MY_REPORT, report).header("Authorization", reporterAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.resolution").doesNotHaveJsonPath());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(sender)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.notifications[0].sanctionId").value(sanctionId))
				.andExpect(jsonPath("$.notifications[0].reportId").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.notifications[0].reporterUserId").doesNotHaveJsonPath());
	}

	@Test
	void leavesGroupReportAndReportWithoutValidSenderEvidenceInReview() throws Exception {
		long reporter = createUser();
		long moderator = createUser();
		createAdmin(moderator, true);
		String operator = authorization(moderator);
		long groupReport = createReport(reporter, 1111);
		long expiredEvidenceReport = createReport(reporter, 2222);
		jdbc.sql("UPDATE reports SET target_type = 'GROUP' WHERE id = :id").param("id", groupReport).update();
		createEvidence(expiredEvidenceReport, 1, 0);
		String warning = "{\"type\":\"WARNING\",\"reason\":\"커뮤니티 규칙 위반\"}";
		for (long report : new long[]{groupReport, expiredEvidenceReport}) {
			mvc.perform(post(REVIEW, report).header("Authorization", operator)).andExpect(status().isNoContent());
			mvc.perform(post(SANCTION, report).header("Authorization", operator)
							.contentType("application/json").content(warning))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("REPORT_SANCTION_TARGET_UNAVAILABLE"));
			assertThat(jdbc.sql("SELECT status FROM reports WHERE id = :id")
					.param("id", report).query(String.class).single()).isEqualTo("REVIEWING");
			assertThat(jdbc.sql("SELECT id FROM user_sanctions WHERE report_id = :report")
					.param("report", report).query(Long.class).list()).isEmpty();
		}
	}

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
		registry.add("domeet.signup.photo-directory", () -> photoDirectory.toString());
	}

	@Test
	void capturesUserAndGroupProfilesAndRetainsPhotoAfterOriginalIsRemoved() throws Exception {
		long reporter = createUser();
		long target = createUser();
		long moderator = createUser();
		createAdmin(moderator, true);
		createRegion();
		String auth = authorization(reporter);
		String operator = authorization(moderator);
		Path photo = photoDirectory.resolve(target + "/" + UUID.randomUUID() + ".jpg");
		Files.createDirectories(photo.getParent());
		ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpg", photo.toFile());
		byte[] originalPhoto = Files.readAllBytes(photo);
		jdbc.sql("""
				INSERT INTO user_profiles (user_id, nickname, profile_image_key, gender, region_code, bio, updated_at)
				VALUES (:user, 'original', :key, 'MALE', 'report-test-dong', 'original bio', statement_timestamp())
				""").param("user", target).param("key", target + "/" + photo.getFileName()).update();
		long group = jdbc.sql("""
				INSERT INTO groups (name, description, region_code, leader_user_id, status,
					creation_request_id, creation_request_hash)
				VALUES ('old group', 'old description', 'report-test-dong', :leader, 'ACTIVE', :requestId, :hash)
				RETURNING id
				""").param("leader", target).param("requestId", UUID.randomUUID())
				.param("hash", "a".repeat(64)).query(Long.class).single();
		String request = "{\"reason\":\"SPAM\"}";
		String userPath = "/api/v1/users/{targetId}/reports";
		String groupPath = "/api/v1/groups/{targetId}/reports";
		long userReport = submitProfile(auth, userPath, target, request);
		long groupReport = submitProfile(auth, groupPath, group, request);
		mvc.perform(post(userPath, target).header("Authorization", auth)
				.contentType("application/json").content(request)).andExpect(status().isConflict());
		mvc.perform(post(groupPath, Long.MAX_VALUE).header("Authorization", auth)
				.contentType("application/json").content(request)).andExpect(status().isNotFound());
		jdbc.sql("UPDATE user_profiles SET nickname = 'changed' WHERE user_id = :id").param("id", target).update();
		jdbc.sql("UPDATE groups SET name = 'changed' WHERE id = :id").param("id", group).update();
		Files.delete(photo);

		mvc.perform(get(DETAIL, userReport).header("Authorization", auth)).andExpect(status().isForbidden());
		var detail = mvc.perform(get(DETAIL, userReport).header("Authorization", operator))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.profileEvidence[0].type").value("USER_PROFILE"))
				.andExpect(jsonPath("$.profileEvidence[0].snapshot.nickname").value("original"))
				.andExpect(jsonPath("$.profileEvidence[0].snapshot.gender").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.profileEvidence[0].snapshot.regionCode").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.profileEvidence[0].hasPhoto").value(true)).andReturn();
		long evidenceId = JsonMapper.shared().readTree(detail.getResponse().getContentAsString())
				.at("/profileEvidence/0/id").asLong();
		mvc.perform(get(IMAGE, userReport, evidenceId, 1).header("Authorization", operator))
				.andExpect(status().isOk()).andExpect(content().bytes(originalPhoto));
		mvc.perform(get(DETAIL, groupReport).header("Authorization", operator))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.profileEvidence[0].type").value("GROUP_PROFILE"))
				.andExpect(jsonPath("$.profileEvidence[0].snapshot.name").value("old group"))
				.andExpect(jsonPath("$.profileEvidence[0].hasPhoto").value(false));
	}

	private void createRegion() {
		jdbc.sql("""
				INSERT INTO regions (code, name, level, is_active)
				VALUES ('report-test-dong', '테스트동', 'EUPMYEONDONG', true) ON CONFLICT (code) DO NOTHING
				""").update();
	}

	private long submitProfile(String authorization, String path, long target, String body) throws Exception {
		var response = mvc.perform(post(path, target).header("Authorization", authorization)
				.contentType("application/json").content(body)).andExpect(status().isCreated()).andReturn();
		return JsonMapper.shared().readTree(response.getResponse().getContentAsString()).path("reportId").asLong();
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void missingPhotoRollsBackBothReportAndEvidence() throws Exception {
		long user = createUser();
		try {
			createRegion();
			jdbc.sql("""
					INSERT INTO user_profiles (user_id, nickname, profile_image_key, gender, region_code, updated_at)
					VALUES (:user, 'profile', :key, 'MALE', 'report-test-dong', statement_timestamp())
					""").param("user", user).param("key", user + "/" + UUID.randomUUID() + ".jpg").update();
			mvc.perform(post("/api/v1/users/{targetId}/reports", user).header("Authorization", authorization(user))
						.contentType("application/json").content("{\"reason\":\"SPAM\"}"))
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.code").value("REPORT_PHOTO_UNAVAILABLE"));
			assertThat(jdbc.sql("SELECT id FROM reports WHERE reporter_user_id = :user")
					.param("user", user).query(Long.class).list()).isEmpty();
		} finally {
			jdbc.sql("DELETE FROM reports WHERE reporter_user_id = :user").param("user", user).update();
			jdbc.sql("DELETE FROM user_profiles WHERE user_id = :user").param("user", user).update();
			jdbc.sql("DELETE FROM user_sessions WHERE user_id = :user").param("user", user).update();
			jdbc.sql("DELETE FROM users WHERE id = :user").param("user", user).update();
		}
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
