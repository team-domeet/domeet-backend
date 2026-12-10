package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.admin.service.TemporaryRestrictionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupDeparturePostgresTests extends GroupTestSupport {
	@Autowired
	private TemporaryRestrictionService restrictions;

	@Test
	void expirationAndDelegationDoNotRestoreThePreviousLeaderAfterTransfer() throws Exception {
		long leader = 900000001L;
		long successor = 900000002L;
		long groupId = seedGroupWithChat(leader);
		addMember(groupId, successor);
		long delegationId = jdbc.sql("""
				INSERT INTO group_leadership_delegations
					(group_id, requester_user_id, target_user_id, status, expires_at, created_at)
				VALUES (:group, :leader, :successor, 'PENDING',
					statement_timestamp() + INTERVAL '24 hours', statement_timestamp()) RETURNING id
				""").param("group", groupId).param("leader", leader).param("successor", successor)
				.query(Long.class).single();
		long adminId = jdbc.sql("""
				INSERT INTO admin_accounts (user_id, role, is_active) VALUES (900000020, 'ADMIN', true) RETURNING id
				""").query(Long.class).single();
		try {
			long restrictionId = jdbc.sql("""
					INSERT INTO user_sanctions (user_id, admin_id, type, status, reason, starts_at, ends_at, created_at)
					VALUES (:user, :admin, 'TEMP_RESTRICTION', 'ACTIVE', 'investigation',
						statement_timestamp() - INTERVAL '1 day', statement_timestamp(),
						statement_timestamp() - INTERVAL '1 day') RETURNING id
					""").param("user", leader).param("admin", adminId).query(Long.class).single();
			jdbc.sql("UPDATE groups SET acting_leader_user_id = :successor WHERE id = :group")
					.param("successor", successor).param("group", groupId).update();
			String authorization = "Bearer " + sessions.issue(successor).accessToken();
			var start = new CountDownLatch(1);
			try (var executor = Executors.newFixedThreadPool(2)) {
				var expiry = executor.submit(() -> {
					assertTrue(start.await(5, TimeUnit.SECONDS));
					restrictions.expireForUser(leader);
					return null;
				});
				var acceptance = executor.submit(() -> {
					assertTrue(start.await(5, TimeUnit.SECONDS));
					mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations/{id}/accept",
									groupId, delegationId).header("Authorization", authorization))
							.andExpect(status().isNoContent());
					return null;
				});
				start.countDown();
				expiry.get(10, TimeUnit.SECONDS);
				acceptance.get(10, TimeUnit.SECONDS);
			}
			assertEquals(new Leadership(successor, null), jdbc.sql("""
					SELECT leader_user_id, acting_leader_user_id FROM groups WHERE id = :id
					""").param("id", groupId).query((row, index) -> new Leadership(
							row.getLong("leader_user_id"), row.getObject("acting_leader_user_id", Long.class))).single());
			assertEquals("EXPIRED", jdbc.sql("SELECT status FROM user_sanctions WHERE id = :id AND released_at = ends_at")
					.param("id", restrictionId).query(String.class).single());
		} finally {
			jdbc.sql("DELETE FROM user_sanctions WHERE admin_id = :id").param("id", adminId).update();
			jdbc.sql("DELETE FROM admin_accounts WHERE id = :id").param("id", adminId).update();
		}
	}

	@Test
	void temporaryRestrictionAndDelegationAcceptanceLeaveOneConsistentLeader() throws Exception {
		long leader = 900000001L;
		long successor = 900000002L;
		long operator = 900000020L;
		long groupId = seedGroupWithChat(leader);
		addMember(groupId, successor);
		long delegationId = jdbc.sql("""
				INSERT INTO group_leadership_delegations
					(group_id, requester_user_id, target_user_id, status, expires_at, created_at)
				VALUES (:groupId, :leader, :successor, 'PENDING',
					statement_timestamp() + INTERVAL '24 hours', statement_timestamp()) RETURNING id
				""").param("groupId", groupId).param("leader", leader).param("successor", successor)
				.query(Long.class).single();
		long adminId = jdbc.sql("""
				INSERT INTO admin_accounts (user_id, role, is_active) VALUES (:user, 'ADMIN', true) RETURNING id
				""").param("user", operator).query(Long.class).single();
		try {
			String adminAuth = "Bearer " + sessions.issue(operator).accessToken();
			String successorAuth = "Bearer " + sessions.issue(successor).accessToken();
			var start = new CountDownLatch(1);
			try (var executor = Executors.newFixedThreadPool(2)) {
				var restriction = executor.submit(() -> {
					assertTrue(start.await(5, TimeUnit.SECONDS));
					return mvc.perform(post("/api/v1/admin/users/{id}/temporary-restrictions", leader)
							.header("Authorization", adminAuth).contentType("application/json")
							.content("{\"days\":1,\"reason\":\"investigation\"}"))
							.andReturn().getResponse().getStatus();
				});
				var acceptance = executor.submit(() -> {
					assertTrue(start.await(5, TimeUnit.SECONDS));
					return mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations/{id}/accept",
									groupId, delegationId).header("Authorization", successorAuth))
							.andReturn().getResponse().getStatus();
				});
				start.countDown();
				assertEquals(201, restriction.get(10, TimeUnit.SECONDS));
				int status = acceptance.get(10, TimeUnit.SECONDS);
				assertTrue(status == 204 || status == 409, "Unexpected delegation response: " + status);
				var leadership = jdbc.sql("SELECT leader_user_id, acting_leader_user_id FROM groups WHERE id = :id")
						.param("id", groupId).query((row, index) -> new Leadership(
								row.getLong("leader_user_id"), row.getObject("acting_leader_user_id", Long.class))).single();
				assertEquals(status == 204 ? new Leadership(successor, null) : new Leadership(leader, successor), leadership);
				assertEquals(status == 204 ? "ACCEPTED" : "PENDING",
						jdbc.sql("SELECT status FROM group_leadership_delegations WHERE id = :id")
								.param("id", delegationId).query(String.class).single());
			}
		} finally {
			jdbc.sql("DELETE FROM admin_audit_logs WHERE admin_id = :id").param("id", adminId).update();
			jdbc.sql("DELETE FROM user_sanctions WHERE admin_id = :id").param("id", adminId).update();
			jdbc.sql("DELETE FROM admin_accounts WHERE id = :id").param("id", adminId).update();
		}
	}

	private record Leadership(long regular, Long acting) {
	}

	@Test
	void memberLeavesAndLosesMembership() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
			.andExpect(status().isNoContent());

		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002 AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002 AND left_at IS NOT NULL AND leave_reason='VOLUNTARY'")
				.param("groupId", groupId).query(Integer.class).single());
	}

	@Test
	void keepsGroupAndChatMembershipActiveWhenChatDepartureFails() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		addMember(groupId, 900000002);
		jdbc.sql("""
				INSERT INTO group_chat_members (chat_room_id,user_id,joined_at,created_at)
				SELECT id,900000002,statement_timestamp()+interval '1 day',statement_timestamp()
				FROM group_chat_rooms WHERE group_id=:groupId
				""").param("groupId", groupId).update();

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isInternalServerError());

		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM group_chat_members cm
				JOIN group_chat_rooms r ON r.id=cm.chat_room_id
				JOIN group_members gm ON gm.group_id=r.group_id AND gm.user_id=cm.user_id
				WHERE r.group_id=:groupId AND cm.user_id=900000002 AND cm.left_at IS NULL AND gm.left_at IS NULL
				""").param("groupId", groupId).query(Integer.class).single());
	}

	@Test
	void leaderMustDelegateBeforeLeaving() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_LEADER_DELEGATION_REQUIRED"));

		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000001 AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
	}

	@Test
	void rejectsStringTargetUserId() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken())
				.contentType("application/json").content("{\"targetUserId\":\"900000002\"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void delegationAcceptanceTransfersLeadershipAndLeavesRequestingLeader() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		addMember(groupId, 900000002);
		String auth = "Bearer " + sessions.issue(900000001).accessToken();
		String body = "{\"targetUserId\":900000002}";

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations", groupId)
				.header("Authorization", auth).contentType("application/json").content(body))
			.andExpect(status().isCreated());
		long delegationId = jdbc.sql("SELECT id FROM group_leadership_delegations WHERE group_id=:groupId AND requester_user_id=900000001 AND target_user_id=900000002")
				.param("groupId", groupId).query(Long.class).single();

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/accept", groupId, delegationId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
			.andExpect(status().isNoContent());

		assertEquals(900000002L, jdbc.sql("SELECT leader_user_id FROM groups WHERE id=:groupId").param("groupId", groupId).query(Long.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000001 AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
		assertEquals("ACCEPTED", jdbc.sql("SELECT status FROM group_leadership_delegations WHERE id=:id")
				.param("id", delegationId).query(String.class).single());
		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM group_chat_members cm
				JOIN group_chat_rooms r ON r.id=cm.chat_room_id
				JOIN group_members gm ON gm.group_id=r.group_id AND gm.user_id=cm.user_id
				WHERE r.group_id=:groupId AND cm.user_id=900000001 AND cm.left_at=gm.left_at
				""").param("groupId", groupId).query(Integer.class).single());
	}

	@Test
	void onlyTargetCanAcceptDelegation() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		long delegationId = jdbc.sql("INSERT INTO group_leadership_delegations (group_id,requester_user_id,target_user_id,status,expires_at,created_at) VALUES (:groupId,900000001,900000002,'PENDING',statement_timestamp()+interval '24 hours',statement_timestamp()) RETURNING id")
				.param("groupId", groupId).query(Long.class).single();

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/accept", groupId, delegationId)
				.header("Authorization", "Bearer " + sessions.issue(900000003).accessToken()))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("GROUP_DELEGATION_TARGET_ONLY"));
		assertEquals(900000001L, jdbc.sql("SELECT leader_user_id FROM groups WHERE id=:groupId").param("groupId", groupId).query(Long.class).single());
	}

	@Test
	void targetRejectsAndRequesterRemainsLeader() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		long delegationId = jdbc.sql("INSERT INTO group_leadership_delegations (group_id,requester_user_id,target_user_id,status,expires_at,created_at) VALUES (:groupId,900000001,900000002,'PENDING',statement_timestamp()+interval '24 hours',statement_timestamp()) RETURNING id")
				.param("groupId", groupId).query(Long.class).single();

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/reject", groupId, delegationId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
			.andExpect(status().isNoContent());

		assertEquals("REJECTED", jdbc.sql("SELECT status FROM group_leadership_delegations WHERE id=:id")
				.param("id", delegationId).query(String.class).single());
		assertEquals(900000001L, jdbc.sql("SELECT leader_user_id FROM groups WHERE id=:groupId").param("groupId", groupId).query(Long.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000001 AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
	}

	@Test
	void expiredDelegationIsRecordedWithoutChangingLeader() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		long delegationId = jdbc.sql("INSERT INTO group_leadership_delegations (group_id,requester_user_id,target_user_id,status,expires_at,created_at) VALUES (:groupId,900000001,900000002,'PENDING',statement_timestamp()-interval '1 second',statement_timestamp()-interval '1 day') RETURNING id")
				.param("groupId", groupId).query(Long.class).single();

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/accept", groupId, delegationId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_DELEGATION_CONFLICT"));

		assertEquals("EXPIRED", jdbc.sql("SELECT status FROM group_leadership_delegations WHERE id=:id")
				.param("id", delegationId).query(String.class).single());
		assertEquals(900000001L, jdbc.sql("SELECT leader_user_id FROM groups WHERE id=:groupId").param("groupId", groupId).query(Long.class).single());
	}

	@Test
	void rejectsTransferWhenTargetAlreadyLeadsThreeGroups() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		seedGroup(900000002);
		seedGroup(900000002);
		seedGroup(900000002);

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken())
				.contentType("application/json").content("{\"targetUserId\":900000002}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_LEADERSHIP_LIMIT_EXCEEDED"));

		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_leadership_delegations WHERE group_id=:groupId")
				.param("groupId", groupId).query(Integer.class).single());
	}

	@Test
	void serializesConcurrentAcceptanceOfOneDelegation() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		long delegationId = jdbc.sql("INSERT INTO group_leadership_delegations (group_id,requester_user_id,target_user_id,status,expires_at,created_at) VALUES (:groupId,900000001,900000002,'PENDING',statement_timestamp()+interval '24 hours',statement_timestamp()) RETURNING id")
				.param("groupId", groupId).query(Long.class).single();
		String access = "Bearer " + sessions.issue(900000002).accessToken();
		var ready = new CountDownLatch(2);
		var start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> first = executor.submit(() -> acceptAfterStart(groupId, delegationId, access, ready, start));
			Future<Integer> second = executor.submit(() -> acceptAfterStart(groupId, delegationId, access, ready, start));
			assertTrue(ready.await(2, TimeUnit.SECONDS));
			start.countDown();
			var results = java.util.List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
			assertEquals(1, results.stream().filter(code -> code == 204).count());
			assertEquals(1, results.stream().filter(code -> code == 409).count());
			assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000001 AND left_at IS NOT NULL")
					.param("groupId", groupId).query(Integer.class).single());
		} finally {
			start.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void newDelegationCancelsPreviousPendingRequest() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		addMember(groupId, 900000003);
		String auth = "Bearer " + sessions.issue(900000001).accessToken();

		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations", groupId)
				.header("Authorization", auth).contentType("application/json").content("{\"targetUserId\":900000002}"))
			.andExpect(status().isCreated());
		mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations", groupId)
				.header("Authorization", auth).contentType("application/json").content("{\"targetUserId\":900000003}"))
			.andExpect(status().isCreated());

		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_leadership_delegations WHERE group_id=:groupId AND status='CANCELLED'")
				.param("groupId", groupId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_leadership_delegations WHERE group_id=:groupId AND status='PENDING'")
				.param("groupId", groupId).query(Integer.class).single());
	}

	private int acceptAfterStart(long groupId, long delegationId, String access, CountDownLatch ready, CountDownLatch start)
			throws Exception {
		ready.countDown();
		if (!start.await(2, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting to start acceptance");
		return mvc.perform(post("/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/accept", groupId, delegationId)
				.header("Authorization", access)).andReturn().getResponse().getStatus();
	}
}
