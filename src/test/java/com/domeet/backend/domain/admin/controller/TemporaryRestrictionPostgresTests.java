package com.domeet.backend.domain.admin.controller;

import com.domeet.backend.domain.admin.service.TemporaryRestrictionExpiration;
import com.domeet.backend.domain.admin.service.SanctionAppealService;
import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerificationChannel;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerifiedFields;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import jakarta.persistence.EntityManager;
import java.util.Base64;
import java.util.UUID;
import java.util.Optional;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("group-mock")
class TemporaryRestrictionPostgresTests {
	private static final String START = "/api/v1/admin/users/{userId}/temporary-restrictions";
	private static final String RELEASE = START + "/{restrictionId}/releases";
	private static final String OWN_STATUS = "/api/v1/users/me/temporary-restriction";
	private static final String FORMAL = "/api/v1/admin/users/{userId}/sanctions";
	private static final String OWN_SUSPENSION = "/api/v1/users/me/suspension";
	private static final String APPEALS = "/api/v1/users/me/sanctions/{id}/appeals";
	private static final String IDENTITY = "/api/v1/users/me/sanctions/{id}/appeal-identity-verifications";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcClient jdbc;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private LoginSessionService sessions;
	@Autowired
	private TemporaryRestrictionExpiration restrictions;
	@Autowired
	private SanctionAppealService appeals;
	@MockitoBean
	private PortOneClient portOne;

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
		registry.add("DOMEET_IDENTITY_HMAC_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@Test
	void servesOperatorConsoleWithSecurityHeadersAndNoPrivateData() throws Exception {
		mvc.perform(get("/operator/index.html")).andExpect(status().isOk())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Frame-Options", "DENY"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("운영자 로그인")));
		mvc.perform(get("/operator/config")).andExpect(status().isOk()).andExpect(jsonPath("$.googleClientId").exists());
		mvc.perform(get("/api/v1/admin/session")).andExpect(status().isUnauthorized());
	}

	@Test
	void verifiesAppealIdentityAndSeparatesReviewersBeforeReducingAnActiveSuspension() throws Exception {
		String issuer = operatorAuthorization();
		String reviewer = operatorAuthorization();
		long user = createUser();
		String userAuth = authorization(user);
		String otherAuth = authorization(createUser());
		String ci = "appeal-member-ci";
		var mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
		jdbc.sql("UPDATE users SET verified_identity_key = :key WHERE id = :id")
				.param("key", Base64.getEncoder().encodeToString(mac.doFinal(ci.getBytes(StandardCharsets.UTF_8))))
				.param("id", user).update();
		entityManager.flush();
		entityManager.clear();
		long sanction = issueFormal(issuer, user, "SUSPEND_30D");
		when(portOne.verificationChannel()).thenReturn(Optional.of(new VerificationChannel("test-store", "test-channel")));
		mvc.perform(post(IDENTITY, sanction).header("Authorization", otherAuth)).andExpect(status().isConflict());
		var started = mvc.perform(post(IDENTITY, sanction).header("Authorization", userAuth))
				.andExpect(status().isCreated()).andReturn();
		UUID attempt = UUID.fromString(JsonMapper.shared().readTree(started.getResponse().getContentAsString())
				.path("verificationId").asString());
		String body = "{\"verificationId\":\"" + attempt + "\",\"reason\":\"상황 재확인 요청\"}";
		when(portOne.findVerifiedFields(attempt)).thenReturn(Optional.of(new VerifiedFields(null, "someone-else")));
		mvc.perform(post(APPEALS, sanction).header("Authorization", userAuth).contentType(MediaType.APPLICATION_JSON)
				.content(body)).andExpect(status().isForbidden());
		when(portOne.findVerifiedFields(attempt)).thenReturn(Optional.of(new VerifiedFields(null, ci)));
		var png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
		var submitted = mvc.perform(multipart(APPEALS, sanction)
						.file(new MockMultipartFile("request", "request.json", "application/json", body.getBytes(StandardCharsets.UTF_8)))
						.file(new MockMultipartFile("photo", "evidence.png", "image/png", png.toByteArray()))
						.header("Authorization", userAuth)).andExpect(status().isCreated()).andReturn();
		long appeal = JsonMapper.shared().readTree(submitted.getResponse().getContentAsString()).path("appealId").asLong();
		mvc.perform(post(APPEALS, sanction).header("Authorization", userAuth).contentType(MediaType.APPLICATION_JSON)
				.content(body)).andExpect(status().isConflict());
		mvc.perform(get(APPEALS, sanction).header("Authorization", otherAuth)).andExpect(status().isNotFound());

		String root = "/api/v1/admin/sanction-appeals/{id}";
		mvc.perform(get("/api/v1/admin/session").header("Authorization", userAuth)).andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/admin/session").header("Authorization", reviewer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ADMIN"));
		mvc.perform(get(root, appeal).header("Authorization", userAuth)).andExpect(status().isForbidden());
		mvc.perform(get(root, appeal).header("Authorization", reviewer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.sanction.type").value("SUSPEND_30D"))
				.andExpect(jsonPath("$.userId").value(user))
				.andExpect(jsonPath("$.review.hasAttachment").value(true));
		assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_logs WHERE action='VIEW_SANCTION_APPEAL' AND target_id=:id")
				.param("id", appeal).query(Integer.class).single()).isEqualTo(1);
		mvc.perform(get(FORMAL, user).header("Authorization", userAuth)).andExpect(status().isForbidden());
		mvc.perform(get(FORMAL, user).header("Authorization", reviewer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.activeRestriction.id").value(sanction))
				.andExpect(jsonPath("$.history[0].type").value("SUSPEND_30D"));
		mvc.perform(get(root + "/attachment", appeal).header("Authorization", userAuth)).andExpect(status().isForbidden());
		mvc.perform(get(root + "/attachment", appeal).header("Authorization", reviewer))
				.andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG));
		var future = jdbc.sql("SELECT statement_timestamp() + INTERVAL '100 days'")
				.query(java.time.OffsetDateTime.class).single().toInstant();
		mvc.perform(post(root + "/attachment-retention-extensions", appeal).header("Authorization", reviewer)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"basis\":\"LEGAL_OBLIGATION\",\"reason\":\"보존 근거\",\"expiresAt\":\"" + future + "\"}"))
				.andExpect(status().isNoContent());
		assertThat(jdbc.sql("SELECT retention_reason FROM appeal_attachments WHERE appeal_id = :id")
				.param("id", appeal).query(String.class).single()).startsWith("LEGAL_OBLIGATION");
		String decision = "{\"outcome\":\"REDUCED\",\"reason\":\"감경 근거 확인\"}";
		mvc.perform(post(root + "/decisions", appeal).header("Authorization", issuer)
				.contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isForbidden());
		jdbc.sql("UPDATE sanction_appeals SET due_at = statement_timestamp() WHERE id = :id")
				.param("id", appeal).update();
		mvc.perform(get(APPEALS, sanction).header("Authorization", userAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELAYED"));
		String extension = "{\"days\":7,\"reason\":\"추가 검토\"}";
		mvc.perform(post(root + "/extensions", appeal).header("Authorization", reviewer)
				.contentType(MediaType.APPLICATION_JSON).content(extension)).andExpect(status().isNoContent());
		mvc.perform(post(root + "/extensions", appeal).header("Authorization", reviewer)
				.contentType(MediaType.APPLICATION_JSON).content(extension)).andExpect(status().isConflict());
		jdbc.sql("""
				UPDATE user_sanctions SET starts_at = starts_at - INTERVAL '8 days',
					ends_at = ends_at - INTERVAL '8 days' WHERE id = :id
				""").param("id", sanction).update();
		entityManager.clear();
		mvc.perform(post(root + "/decisions", appeal).header("Authorization", reviewer)
				.contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isNoContent());
		mvc.perform(get(APPEALS, sanction).header("Authorization", userAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.result").value("REDUCED"))
				.andExpect(jsonPath("$.reviewerAdminId").doesNotHaveJsonPath());
		mvc.perform(get("/api/v1/notifications").header("Authorization", userAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].type").value("SANCTION_APPEAL_RESOLVED"));
		jdbc.sql("UPDATE appeal_attachments SET expires_at = statement_timestamp() WHERE appeal_id = :id")
				.param("id", appeal).update();
		mvc.perform(get(root + "/attachment", appeal).header("Authorization", reviewer)).andExpect(status().isNotFound());
		appeals.deleteExpiredAppealData();
		assertThat(jdbc.sql("SELECT id FROM appeal_attachments WHERE appeal_id = :id")
				.param("id", appeal).query(Long.class).optional()).isEmpty();
	}

	@Test
	void rejectsAppealIdentityOnceWarningNotificationWindowCloses() throws Exception {
		long member = createUser();
		String auth = authorization(member);
		long warning = issueFormal(operatorAuthorization(), member, "WARNING");
		jdbc.sql("UPDATE user_sanctions SET notified_at = statement_timestamp() - INTERVAL '14 days' WHERE id = :id")
				.param("id", warning).update();
		mvc.perform(post(IDENTITY, warning).header("Authorization", auth)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SANCTION_APPEAL_NOT_ELIGIBLE"));
	}

	private long issueFormal(String operator, long userId, String type) throws Exception {
		var response = mvc.perform(post(FORMAL, userId).header("Authorization", operator)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"type\":\"" + type + "\",\"reason\":\"규칙 위반\"}"))
				.andExpect(status().isCreated()).andReturn();
		return JsonMapper.shared().readTree(response.getResponse().getContentAsString()).path("id").asLong();
	}

	@Test
	void issuingPermanentSanctionRemovesMembershipAndTransfersRegularLeadership() throws Exception {
		String operator = operatorAuthorization();
		long leader = createUser();
		long first = createUser();
		long later = createUser();
		long groupId = createGroup(leader);
		addMember(groupId, leader, 4);
		addMember(groupId, later, 1);
		addMember(groupId, first, 3);
		createGroup(first);
		createGroup(first);
		createGroup(first);
		long id = issueFormal(operator, leader, "PERMANENT");
		assertThat(jdbc.sql("SELECT type FROM user_sanctions WHERE id = :id AND ends_at IS NULL")
				.param("id", id).query(String.class).single()).isEqualTo("PERMANENT");
		assertThat(jdbc.sql("SELECT leader_user_id FROM groups WHERE id = :id")
				.param("id", groupId).query(Long.class).single()).isEqualTo(later);
		assertThat(jdbc.sql("""
				SELECT leave_reason FROM group_members WHERE group_id = :group AND user_id = :leader AND left_at IS NOT NULL
				""").param("group", groupId).param("leader", leader).query(String.class).single())
				.isEqualTo("PERMANENT_SANCTION");
		assertThat(actingLeader(groupId)).isNull();
	}

	@Test
	void issuingPermanentSanctionToLastMemberDisbandsGroup() throws Exception {
		String operator = operatorAuthorization();
		long leader = createUser();
		long groupId = createGroup(leader);
		addMember(groupId, leader, 1);

		issueFormal(operator, leader, "PERMANENT");

		assertThat(jdbc.sql("SELECT status FROM groups WHERE id = :id")
				.param("id", groupId).query(String.class).single()).isEqualTo("DISBANDED");
		assertThat(jdbc.sql("""
				SELECT leave_reason FROM group_members WHERE group_id = :id AND left_at IS NOT NULL
				""").param("id", groupId).query(String.class).single()).isEqualTo("PERMANENT_SANCTION");
	}

	@Test
	void keepsGroupWithoutLeaderUntilARestrictedMemberCanTakeOver() throws Exception {
		String operator = operatorAuthorization();
		long leader = createUser();
		long remaining = createUser();
		long outsider = createUser();
		long groupId = createGroup(leader);
		addMember(groupId, leader, 4);
		addMember(groupId, remaining, 2);
		String memberAuth = authorization(remaining);
		long temporary = start(operator, remaining, "{\"days\":1,\"reason\":\"조사\"}");
		issueFormal(operator, leader, "PERMANENT");

		assertThat(jdbc.sql("""
				SELECT status FROM groups WHERE id = :id AND leader_user_id IS NULL AND acting_leader_user_id IS NULL
				""").param("id", groupId).query(String.class).single()).isEqualTo("ACTIVE");
		mvc.perform(post("/api/v1/groups/{id}/invitations", groupId)
				.header("Authorization", authorization(outsider))).andExpect(status().isForbidden());
		mvc.perform(post("/api/v1/groups/{id}/invitations", groupId)
				.header("Authorization", memberAuth)).andExpect(status().isForbidden());

		mvc.perform(post(RELEASE, remaining, temporary).header("Authorization", operator)
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"조사 종료\"}"))
				.andExpect(status().isNoContent());
		assertThat(jdbc.sql("SELECT leader_user_id FROM groups WHERE id = :id")
				.param("id", groupId).query(Long.class).single()).isEqualTo(remaining);
		mvc.perform(post("/api/v1/groups/{id}/invitations", groupId)
				.header("Authorization", memberAuth)).andExpect(status().isCreated());
	}

	@Test
	void permanentRestrictionDoesNotExpireAndCanBeReleasedThroughAppeal() throws Exception {
		long member = createUser();
		long originalOperator = createUser();
		long adminId = jdbc.sql("""
				INSERT INTO admin_accounts (user_id, role, is_active) VALUES (:user, 'ADMIN', true) RETURNING id
				""").param("user", originalOperator).query(Long.class).single();
		long sanctionId = jdbc.sql("""
				INSERT INTO user_sanctions (user_id, admin_id, type, status, reason, starts_at, created_at, notified_at)
				VALUES (:user, :admin, 'PERMANENT', 'ACTIVE', '규칙 위반',
					statement_timestamp() - INTERVAL '1 day', statement_timestamp(), statement_timestamp())
				RETURNING id
				""").param("user", member).param("admin", adminId).query(Long.class).single();
		String auth = authorization(member);
		restrictions.expire();
		mvc.perform(get("/api/v1/notifications").header("Authorization", auth)).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		mvc.perform(get(OWN_SUSPENSION).header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.type").value("PERMANENT"))
				.andExpect(jsonPath("$.endsAt").doesNotExist());
		when(portOne.verificationChannel()).thenReturn(Optional.of(new VerificationChannel("test-store", "test-channel")));
		mvc.perform(post(IDENTITY, sanctionId).header("Authorization", auth)).andExpect(status().isCreated());
		long appeal = jdbc.sql("""
				INSERT INTO sanction_appeals (sanction_id, user_id, reason, status, due_at, created_at)
				VALUES (:sanction, :user, '검토 요청', 'RECEIVED',
					statement_timestamp() + INTERVAL '7 days', statement_timestamp()) RETURNING id
				""").param("sanction", sanctionId).param("user", member).query(Long.class).single();
		mvc.perform(post("/api/v1/admin/sanction-appeals/{id}/decisions", appeal)
				.header("Authorization", operatorAuthorization()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"outcome\":\"RELEASED\",\"reason\":\"검토 후 해제\"}")).andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/notifications").header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.notifications[0].type").value("SANCTION_APPEAL_RESOLVED"));
		assertThat(jdbc.sql("SELECT status FROM user_sanctions WHERE id = :id").param("id", sanctionId)
				.query(String.class).single()).isEqualTo("RELEASED");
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

	@Test
	void issuesWarningAndConvertsTemporaryRestrictionToSuspensionWithElapsedTimeCredited() throws Exception {
		String operator = operatorAuthorization();
		long member = createUser();
		String memberAuth = authorization(member);
		String warning = "{\"type\":\"WARNING\",\"reason\":\"커뮤니티 규칙 위반\"}";
		mvc.perform(post(FORMAL, member).header("Authorization", memberAuth)
				.contentType(MediaType.APPLICATION_JSON).content(warning)).andExpect(status().isForbidden());
		mvc.perform(post(FORMAL, member).header("Authorization", operator)
				.contentType(MediaType.APPLICATION_JSON).content(warning)).andExpect(status().isCreated());
		mvc.perform(get("/api/v1/notifications").header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].type").value("SANCTION_ISSUED"));
		long temporary = start(operator, member, "{\"days\":3,\"reason\":\"investigation\"}");
		jdbc.sql("""
				UPDATE user_sanctions SET starts_at = starts_at - INTERVAL '1 day',
					ends_at = ends_at - INTERVAL '1 day' WHERE id = :id
				""").param("id", temporary).update();
		String suspension = "{\"type\":\"SUSPEND_7D\",\"reason\":\"커뮤니티 규칙 반복 위반\"}";
		var result = mvc.perform(post(FORMAL, member).header("Authorization", operator)
				.contentType(MediaType.APPLICATION_JSON).content(suspension))
				.andExpect(status().isCreated()).andReturn();
		long id = JsonMapper.shared().readTree(result.getResponse().getContentAsString()).path("id").asLong();
		assertThat(jdbc.sql("""
				SELECT a.starts_at = b.starts_at AND a.status = 'RELEASED'
					AND b.ends_at = a.starts_at + INTERVAL '7 days'
				FROM user_sanctions a CROSS JOIN user_sanctions b WHERE a.id = :temporary AND b.id = :formal
				""").param("temporary", temporary).param("formal", id).query(Boolean.class).single()).isTrue();
		mvc.perform(post(FORMAL, member).header("Authorization", operator)
				.contentType(MediaType.APPLICATION_JSON).content(suspension)).andExpect(status().isConflict());
		mvc.perform(get("/api/v1/notifications").header("Authorization", memberAuth))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		mvc.perform(get(OWN_STATUS).header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.restricted").value(false));
		mvc.perform(get(OWN_SUSPENSION).header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.type").value("SUSPEND_7D"))
				.andExpect(jsonPath("$.reason").value("커뮤니티 규칙 반복 위반"));
		mvc.perform(post(FORMAL + "/{sanctionId}/releases", member, id).header("Authorization", operator)
						.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"해제\"}"))
				.andExpect(status().isNoContent());
		mvc.perform(get(OWN_SUSPENSION).header("Authorization", memberAuth)).andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/notifications").header("Authorization", memberAuth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].type").value("SANCTION_ENDED"));
		assertThat(jdbc.sql("""
				SELECT count(*) FROM notifications WHERE user_id = :id
					AND expires_at - created_at = INTERVAL '30 days'
				""").param("id", member).query(Integer.class).single()).isEqualTo(3);
	}

	@Test
	void createsOneNoticeWhenFormalSuspensionExpires() throws Exception {
		String operator = operatorAuthorization();
		long member = createUser();
		var response = mvc.perform(post(FORMAL, member).header("Authorization", operator)
				.contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"SUSPEND_30D\",\"reason\":\"규칙 위반\"}"))
				.andExpect(status().isCreated()).andReturn();
		long id = JsonMapper.shared().readTree(response.getResponse().getContentAsString()).path("id").asLong();
		jdbc.sql("""
				UPDATE user_sanctions SET starts_at = statement_timestamp() - INTERVAL '720 hours',
					ends_at = statement_timestamp() WHERE id = :id
				""").param("id", id).update();
		restrictions.expire();
		restrictions.expire();
		assertThat(jdbc.sql("""
				SELECT count(*) FROM notifications WHERE user_id = :id AND type = 'SANCTION_ENDED'
				""").param("id", member).query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void succeedsByJoinOrderAndRestoresTheRegularLeaderAfterExpiry() throws Exception {
		String admin = operatorAuthorization();
		long leader = createUser();
		long earlier = createUser();
		long later = createUser();
		long groupId = createGroup(leader);
		addMember(groupId, leader, 4);
		addMember(groupId, later, 1);
		addMember(groupId, earlier, 3);
		String earlierAuth = authorization(earlier);
		String laterAuth = authorization(later);
		String request = "{\"reason\":\"investigation\",\"days\":1}";
		long leaderRestriction = start(admin, leader, request);
		assertThat(actingLeader(groupId)).isEqualTo(earlier);
		mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId).header("Authorization", earlierAuth))
				.andExpect(status().isCreated());
		mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId).header("Authorization", laterAuth))
				.andExpect(status().isForbidden());
		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations", groupId)
						.header("Authorization", earlierAuth).contentType(MediaType.APPLICATION_JSON)
						.content("{\"targetUserId\":" + later + "}")).andExpect(status().isForbidden());
		jdbc.sql("""
				INSERT INTO interests (id,name,display_order,is_active) VALUES (31009,'승계 테스트',1,true)
				ON CONFLICT (id) DO NOTHING
				""").update();
		String update = """
				{"name":"변경한 그룹","description":null,"profileImageKey":null,
					"regionCode":"test-acting-dong","interestIds":[31009]}
				""";
		mvc.perform(put("/api/v1/groups/{groupId}", groupId).header("Authorization", earlierAuth)
						.contentType(MediaType.APPLICATION_JSON).content(update))
				.andExpect(status().isOk()).andExpect(jsonPath("$.name").value("변경한 그룹"));
		long earlierRestriction = start(admin, earlier, request);
		assertThat(actingLeader(groupId)).isEqualTo(later);
		mvc.perform(post(RELEASE, earlier, earlierRestriction).header("Authorization", admin)
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"released\"}"))
				.andExpect(status().isNoContent());
		assertThat(actingLeader(groupId)).isEqualTo(later);
		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId).header("Authorization", laterAuth))
				.andExpect(status().isNoContent());
		assertThat(actingLeader(groupId)).isEqualTo(earlier);
		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId).header("Authorization", earlierAuth))
				.andExpect(status().isNoContent());
		assertThat(actingLeader(groupId)).isNull();
		assertThat(jdbc.sql("SELECT status FROM groups WHERE id = :id").param("id", groupId)
				.query(String.class).single()).isEqualTo("ACTIVE");
		addMember(groupId, earlier, 0);
		addMember(groupId, later, 0);
		start(admin, earlier, request);
		assertThat(actingLeader(groupId)).isEqualTo(later);
		jdbc.sql("""
				UPDATE user_sanctions SET starts_at = statement_timestamp() - INTERVAL '1 day',
					ends_at = statement_timestamp() WHERE id = :id
				""").param("id", leaderRestriction).update();
		mvc.perform(put("/api/v1/groups/{groupId}", groupId).header("Authorization", laterAuth)
						.contentType(MediaType.APPLICATION_JSON).content(update)).andExpect(status().isForbidden());
		restrictions.expire();
		assertThat(actingLeader(groupId)).isNull();
		mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", authorization(leader))).andExpect(status().isCreated());
	}

	private Long actingLeader(long groupId) {
		entityManager.flush();
		return jdbc.sql("SELECT acting_leader_user_id FROM groups WHERE id = :id")
				.param("id", groupId).query(Long.class).optional().orElse(null);
	}

	private long createGroup(long leader) {
		jdbc.sql("""
				INSERT INTO regions (code, name, level, is_active) VALUES ('test-acting-dong', '테스트동', 'EUPMYEONDONG', true)
				ON CONFLICT (code) DO NOTHING
				""").update();
		return jdbc.sql("""
				INSERT INTO groups (name, region_code, leader_user_id, status, creation_request_id, creation_request_hash)
				VALUES ('테스트 그룹', 'test-acting-dong', :leader, 'ACTIVE', :requestId, :hash)
				RETURNING id
				""").param("leader", leader).param("requestId", UUID.randomUUID()).param("hash", "a".repeat(64))
				.query(Long.class).single();
	}

	private void addMember(long groupId, long userId, int daysAgo) {
		jdbc.sql("""
				INSERT INTO group_members (group_id, user_id, joined_at)
				VALUES (:groupId, :userId, statement_timestamp() - :days * INTERVAL '1 day')
				""").param("groupId", groupId).param("userId", userId).param("days", daysAgo).update();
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
