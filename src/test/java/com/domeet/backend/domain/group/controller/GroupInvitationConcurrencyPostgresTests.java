package com.domeet.backend.domain.group.controller;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

	@Test
	void serializesConcurrentAcceptsForOneInviteAndLastGroupSlot() throws Exception {
		long groupId = seedGroup(900000001);
		String sharedInvite = issue(groupId);
		var sameInvite = acceptConcurrently(sharedInvite, 900000002, 900000003);
		assertEquals(1, sameInvite.stream().filter(result -> result.getResponse().getStatus() == 201).count());
		assertEquals(1, sameInvite.stream().filter(result -> result.getResponse().getStatus() == 409).count());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());

		long almostFullGroup = seedGroup(900000001);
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
