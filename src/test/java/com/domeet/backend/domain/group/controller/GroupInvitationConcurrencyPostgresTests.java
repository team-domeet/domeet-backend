package com.domeet.backend.domain.group.controller;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002,900000003")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupInvitationConcurrencyPostgresTests extends GroupTestSupport {

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void serializesConcurrentAcceptsForOneInviteAndLastGroupSlot() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		String sharedInvite = issue(groupId);
		var sameInvite = acceptConcurrently(sharedInvite, 900000002, 900000003);
		assertEquals(1, sameInvite.stream().filter(result -> result.getResponse().getStatus() == 201).count());
		assertEquals(1, sameInvite.stream().filter(result -> result.getResponse().getStatus() == 409).count());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());

		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM group_chat_members m JOIN group_chat_rooms r ON r.id=m.chat_room_id
				WHERE r.group_id=:groupId AND m.user_id<>900000001 AND m.left_at IS NULL
				""").param("groupId", groupId).query(Integer.class).single());

		long almostFullGroup = seedGroupWithChat(900000001);
		for (long userId : List.of(900000004L, 900000005L, 900000006L, 900000007L)) {
			ensureUser(userId);
			addMember(almostFullGroup, userId);
		}
		String firstInvite = issue(almostFullGroup);
		String secondInvite = issue(almostFullGroup);
		var competing = acceptConcurrently(firstInvite, 900000002, secondInvite, 900000003);
		assertEquals(1, competing.stream().filter(result -> result.getResponse().getStatus() == 201).count());
		long fullErrors = 0;
		for (MvcResult result : competing) {
			if (result.getResponse().getStatus() == 409 && result.getResponse().getContentAsString().contains("GROUP_FULL")) {
				fullErrors++;
			}
		}
		assertEquals(1, fullErrors);
		assertEquals(6, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND left_at IS NULL")
				.param("groupId", almostFullGroup).query(Integer.class).single());
	}

	@Test
	void revalidatesSessionAfterWaitingForGroupLockBeforeAccepting() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		String token = issue(groupId);
		String accessToken = sessions.issue(900000002).accessToken();
		jdbc.sql("UPDATE user_sessions SET expires_at=statement_timestamp()+interval '1 second' WHERE id=(SELECT id FROM user_sessions WHERE user_id=900000002 ORDER BY created_at DESC LIMIT 1)")
				.update();
		var lockAcquired = new CountDownLatch(1);
		var releaseLock = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		Future<?> lockHolder = null;
		try {
			lockHolder = executor.submit(() -> new TransactionTemplate(transactionManager).execute(status -> {
				jdbc.sql("SELECT id FROM groups WHERE id=:groupId FOR UPDATE").param("groupId", groupId).query(Long.class).single();
				lockAcquired.countDown();
				try {
					if (!releaseLock.await(5, TimeUnit.SECONDS)) {
						throw new IllegalStateException("Timed out waiting to release test group lock");
					}
				} catch (InterruptedException exception) {
					Thread.currentThread().interrupt();
					throw new IllegalStateException(exception);
				}
				return null;
			}));
			assertTrue(lockAcquired.await(2, TimeUnit.SECONDS));
			Future<MvcResult> response = executor.submit(() -> mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
					.header("Authorization", "Bearer " + accessToken)).andReturn());
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
			boolean waitingForGroup = false;
			while (System.nanoTime() < deadline && !waitingForGroup) {
				waitingForGroup = jdbc.sql("SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock' AND query ILIKE '%from groups%'")
						.query(Long.class).single() > 0;
					if (!waitingForGroup) {
						Thread.sleep(50);
					}
			}
			assertTrue(waitingForGroup);
			Thread.sleep(1500);
			releaseLock.countDown();
			MvcResult result = response.get(5, TimeUnit.SECONDS);
			assertEquals(401, result.getResponse().getStatus());
			assertEquals(0, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002 AND left_at IS NULL")
					.param("groupId", groupId).query(Integer.class).single());
		} finally {
			releaseLock.countDown();
			if (lockHolder != null) {
				lockHolder.get(5, TimeUnit.SECONDS);
			}
			executor.shutdownNow();
		}
	}

	private List<MvcResult> acceptConcurrently(String token, long firstUser, long secondUser) throws Exception {
		return acceptConcurrently(token, firstUser, token, secondUser);
	}

	private List<MvcResult> acceptConcurrently(String firstToken, long firstUser, String secondToken, long secondUser) throws Exception {
		String firstAccess = sessions.issue(firstUser).accessToken();
		String secondAccess = sessions.issue(secondUser).accessToken();
		var ready = new CountDownLatch(2);
		var start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<MvcResult> first = executor.submit(() -> requestAfterStart(firstToken, firstAccess, ready, start));
			Future<MvcResult> second = executor.submit(() -> requestAfterStart(secondToken, secondAccess, ready, start));
			ready.await();
			start.countDown();
			return List.of(first.get(), second.get());
		} finally {
			executor.shutdownNow();
		}
	}

	private MvcResult requestAfterStart(String token, String access, CountDownLatch ready, CountDownLatch start) throws Exception {
		ready.countDown();
		start.await();
		return mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", "Bearer " + access)).andReturn();
	}

	private String issue(long groupId) throws Exception {
		var response = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonMapper.shared().readTree(response).get("token").asString();
	}

	private void ensureUser(long userId) {
		jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (:id,'ACTIVE') ON CONFLICT (id) DO NOTHING")
				.param("id", userId).update();
	}
}
