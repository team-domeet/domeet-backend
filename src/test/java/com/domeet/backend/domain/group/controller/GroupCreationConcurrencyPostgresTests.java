package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.chat.service.JpaGroupChatCreator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupCreationConcurrencyPostgresTests extends GroupTestSupport {

	@MockitoSpyBean
	private JpaGroupChatCreator chats;

	@Test
	void concurrentSameRequestCreatesOneGroupAndCallsChatOnce() throws Exception {
		String key = UUID.randomUUID().toString();
		var results = race(900000001, key, 900000001, key);
		assertEquals(List.of(201, 201), statuses(results));
		assertEquals(results.get(0).getResponse().getContentAsString(), results.get(1).getResponse().getContentAsString());
		assertEquals(1, groupCount());
		long id = JsonMapper.shared().readTree(results.get(0).getResponse().getContentAsString()).get("id").asLong();
		verify(chats, times(1)).create(id, 900000001);
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_rooms WHERE group_id=:id").param("id", id).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_members m JOIN group_chat_rooms r ON r.id=m.chat_room_id WHERE r.group_id=:id AND m.user_id=900000001 AND m.left_at IS NULL").param("id", id).query(Integer.class).single());
	}

	@Test
	void differentMembersCannotClaimTheSameRequestKeyConcurrently() throws Exception {
		String key = UUID.randomUUID().toString();
		var results = race(900000001, key, 900000002, key);
		assertEquals(List.of(201, 409), statuses(results));
		assertEquals(1, groupCount());
		for (var result : results) {
			if (result.getResponse().getStatus() == 409) {
				var body = JsonMapper.shared().readTree(result.getResponse().getContentAsString());
				assertEquals("GROUP_CREATION_REQUEST_CONFLICT", body.get("code").asString());
				assertEquals(2, body.size());
			}
		}
		verify(chats, times(1)).create(anyLong(), anyLong());
	}

	@Test
	void concurrentDifferentKeysCannotExceedThreeLeaderships() throws Exception {
		seedGroup(900000001);
		seedGroup(900000001);
		var results = race(900000001, UUID.randomUUID().toString(), 900000001, UUID.randomUUID().toString());
		assertEquals(List.of(201, 409), statuses(results));
		assertEquals(3, groupCount());
	}

	@Test
	void concurrentDifferentKeysCannotExceedFiveMemberships() throws Exception {
		seedMemberships(4);
		var results = race(900000001, UUID.randomUUID().toString(), 900000001, UUID.randomUUID().toString());
		assertEquals(List.of(201, 409), statuses(results));
		assertEquals(5, groupCount());
	}

	private List<Integer> statuses(List<MvcResult> results) {
		return results.stream().map(result -> result.getResponse().getStatus()).sorted().toList();
	}

	private List<MvcResult> race(long firstUser, String firstKey, long secondUser, String secondKey) throws Exception {
		String firstToken = sessions.issue(firstUser).accessToken();
		String secondToken = sessions.issue(secondUser).accessToken();
		String body = JsonMapper.shared().writeValueAsString(payload());
		var ready = new CountDownLatch(2);
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			Callable<MvcResult> first = operation(firstToken, firstKey, body, ready, start);
			Callable<MvcResult> second = operation(secondToken, secondKey, body, ready, start);
			var one = executor.submit(first);
			var two = executor.submit(second);
			assertTrue(ready.await(10, TimeUnit.SECONDS));
			start.countDown();
			return List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS));
		} finally {
			start.countDown();
		}
	}

	private Callable<MvcResult> operation(String token, String key, String body, CountDownLatch ready, CountDownLatch start) {
		return () -> {
			ready.countDown();
			if (!start.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Concurrent group creation did not start");
			}
			return mvc.perform(post("/api/v1/groups").header("Authorization", "Bearer " + token)
					.header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
		};
	}
}
