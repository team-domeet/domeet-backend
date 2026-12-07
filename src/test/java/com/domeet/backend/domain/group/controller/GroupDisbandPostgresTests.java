package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.service.GroupDepartureEffects;
import com.domeet.backend.domain.group.service.GroupDisbandmentEffects;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupDisbandPostgresTests extends GroupTestSupport {

	@MockitoBean
	private GroupDisbandmentEffects disbandments;

	@MockitoBean
	private GroupDepartureEffects departures;

	@Test
	void lastMemberLeavesAndGroupIsDisbandedOnce() throws Exception {
		long groupId = seedGroup(900000001);

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
			.andExpect(status().isNoContent());

		assertEquals("DISBANDED", jdbc.sql("SELECT status FROM groups WHERE id=:groupId").param("groupId", groupId).query(String.class).single());
		assertTrue(jdbc.sql("SELECT disbanded_at IS NOT NULL FROM groups WHERE id=:groupId").param("groupId", groupId).query(Boolean.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000001 AND left_at IS NOT NULL AND leave_reason='VOLUNTARY'")
				.param("groupId", groupId).query(Integer.class).single());
		verify(disbandments).endActiveVotes(eq(groupId), any(Instant.class));
		verify(disbandments).removeFromDiscovery(groupId);
		verify(disbandments).deleteGroupChatContentPreservingEvidence(eq(groupId), any(Instant.class));
		verify(disbandments).closeOfficialChatsIfGroupHasNoParticipants(eq(groupId), any(Instant.class));
		verifyNoInteractions(departures);

		mvc.perform(get("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
			.andExpect(status().isNotFound());
		mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
			.andExpect(status().isNotFound());
	}

	@Test
	void concurrentDuplicateLastMemberRequestsDisbandOnlyOnce() throws Exception {
		long groupId = seedGroup(900000001);
		String authorization = "Bearer " + sessions.issue(900000001).accessToken();
		var ready = new CountDownLatch(2);
		var start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> first = executor.submit(() -> leaveAfterStart(groupId, authorization, ready, start));
			Future<Integer> second = executor.submit(() -> leaveAfterStart(groupId, authorization, ready, start));
			assertTrue(ready.await(2, TimeUnit.SECONDS));
			start.countDown();
			List<Integer> statuses = List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS)).stream().sorted().toList();
			assertEquals(List.of(204, 404), statuses);
			assertEquals(1, jdbc.sql("SELECT count(*) FROM groups WHERE id=:groupId AND status='DISBANDED'")
					.param("groupId", groupId).query(Integer.class).single());
			verify(disbandments, times(1)).endActiveVotes(eq(groupId), any(Instant.class));
			verify(disbandments, times(1)).removeFromDiscovery(groupId);
			verify(disbandments, times(1)).deleteGroupChatContentPreservingEvidence(eq(groupId), any(Instant.class));
			verify(disbandments, times(1)).closeOfficialChatsIfGroupHasNoParticipants(eq(groupId), any(Instant.class));
		} finally {
			start.countDown();
			executor.shutdownNow();
		}
	}

	private int leaveAfterStart(long groupId, String authorization, CountDownLatch ready, CountDownLatch start) throws Exception {
		ready.countDown();
		if (!start.await(2, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting to start group departure");
		MvcResult result = mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", authorization)).andReturn();
		return result.getResponse().getStatus();
	}
}
