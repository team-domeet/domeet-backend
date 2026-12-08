package com.domeet.backend.domain.group.controller;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ChatTextMessagePostgresTests extends GroupTestSupport {
	@Test
	void sendsTextAndReturnsTheOriginalResultOnRetry() throws Exception {
		long roomId = roomId(seedGroupWithChat(900000001));
		String auth = authorization(900000001);
		UUID clientId = UUID.randomUUID();
		var original = send(roomId, auth, clientId, "first message")
				.andExpect(status().isCreated()).andExpect(jsonPath("$.content").value("first message"))
				.andReturn().getResponse().getContentAsString();
		var repeated = send(roomId, auth, clientId, "first message").andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		assertEquals(original, repeated);
		send(roomId, auth, clientId, "different").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_ID_CONFLICT"));
		assertEquals(1, countMessages(roomId));
	}

	@Test
	void rejectsNonMembersFormerParticipantsClosedGroupsAndInvalidTokens() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		long roomId = roomId(groupId);
		String leader = authorization(900000001);
		UUID clientId = UUID.randomUUID();
		send(roomId, authorization(900000002), clientId, "hello").andExpect(status().isNotFound());
		send(roomId, "Bearer invalid", clientId, "hello").andExpect(status().isUnauthorized());
		jdbc.sql("UPDATE group_chat_members SET left_at=statement_timestamp() WHERE chat_room_id=:id")
				.param("id", roomId).update();
		send(roomId, leader, clientId, "hello").andExpect(status().isNotFound());

		long closedGroup = seedGroupWithChat(900000001);
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", closedGroup).update();
		send(roomId(closedGroup), leader, clientId, "hello").andExpect(status().isNotFound());
		assertEquals(0, countMessages(roomId));
	}

	@Test
	void storesOneMessageForConcurrentRetriesAndRejectsCrossRoomSenderReferences() throws Exception {
		long roomId = roomId(seedGroupWithChat(900000001));
		long otherRoom = roomId(seedGroupWithChat(900000002));
		String auth = authorization(900000001);
		UUID clientId = UUID.randomUUID();
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<String> request = () -> {
				if (!start.await(5, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Timed out waiting for concurrent send");
				}
				return send(roomId, auth, clientId, "hello").andExpect(status().isCreated())
						.andReturn().getResponse().getContentAsString();
			};
			var first = executor.submit(request);
			var second = executor.submit(request);
			start.countDown();
			assertEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
		}
		assertEquals(1, countMessages(roomId));
		assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id, sender_participant_id, client_message_id, content, created_at)
				SELECT :roomId, id, :clientId, 'wrong room', statement_timestamp() FROM group_chat_members
				WHERE chat_room_id=:otherRoom
				""").param("roomId", roomId).param("clientId", UUID.randomUUID()).param("otherRoom", otherRoom).update());
		send(roomId, auth, UUID.randomUUID(), " \t").andExpect(status().isBadRequest());
		assertEquals(1, countMessages(roomId));
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}

	private long roomId(long groupId) {
		return jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id").param("id", groupId).query(Long.class).single();
	}

	private int countMessages(long roomId) {
		return jdbc.sql("SELECT count(*) FROM chat_messages WHERE chat_room_id=:id").param("id", roomId).query(Integer.class).single();
	}

	private ResultActions send(long roomId, String auth, UUID clientId, String content) throws Exception {
		return mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(Map.of("clientMessageId", clientId, "content", content))));
	}
}
