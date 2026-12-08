package com.domeet.backend.domain.group.controller;

import java.util.HashSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class ChatMessageHistoryPostgresTests extends GroupTestSupport {
	private static final long LEADER = 900000001;
	private static final long MEMBER = 900000002;

	@Test
	void pagesWithoutDuplicatesOrGapsWhenTimestampsTie() throws Exception {
		long roomId = roomId(seedGroupWithChat(LEADER));
		String leader = authorization(LEADER);
		jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id, sender_participant_id, client_message_id, content, created_at)
				SELECT m.chat_room_id, m.id, gen_random_uuid(), 'message ' || n, m.joined_at
				FROM group_chat_members m CROSS JOIN generate_series(1, 35) n
				WHERE m.chat_room_id=:roomId
				""").param("roomId", roomId).update();

		JsonNode first = body(history(roomId, leader, null).andExpect(header().string("Cache-Control", "no-store")));
		assertEquals(30, first.path("messages").size());
		String cursor = first.path("nextCursor").asString();
		JsonNode second = body(history(roomId, leader, cursor));
		assertEquals(5, second.path("messages").size());
		assertTrue(second.path("nextCursor").isNull());
		var ids = new HashSet<Long>();
		long previous = Long.MAX_VALUE;
		for (JsonNode page : java.util.List.of(first, second)) {
			for (JsonNode message : page.path("messages")) {
				long id = message.path("id").asLong();
				assertTrue(id < previous);
				assertTrue(ids.add(id));
				assertEquals(LEADER, message.path("senderUserId").asLong());
				previous = id;
			}
		}
		assertEquals(35, ids.size());
		long otherRoom = roomId(seedGroupWithChat(LEADER));
		history(otherRoom, leader, cursor).andExpect(status().isBadRequest());
	}

	@Test
	void hidesMessagesFromBeforeTheCurrentParticipation() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);

		send(roomId, leader, "before first join");
		join(groupId, leader, member);
		send(roomId, leader, "first participation");
		history(roomId, member, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages.length()").value(1))
				.andExpect(jsonPath("$.messages[0].content").value("first participation"));

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId).header("Authorization", member))
				.andExpect(status().isNoContent());
		history(roomId, member, null).andExpect(status().isNotFound());
		send(roomId, leader, "while absent");
		join(groupId, leader, member);
		send(roomId, leader, "after rejoin");
		history(roomId, member, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages.length()").value(1))
				.andExpect(jsonPath("$.messages[0].content").value("after rejoin"));
	}

	@Test
	void distinguishesEmptyHistoryFromDeniedAccess() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		history(roomId, leader, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages").isEmpty());
		history(roomId, leader, "invalid!").andExpect(status().isBadRequest());
		history(roomId, authorization(MEMBER), null).andExpect(status().isNotFound());
		history(roomId, "Bearer invalid", null).andExpect(status().isUnauthorized());
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", groupId).update();
		history(roomId, leader, null).andExpect(status().isNotFound());
	}

	private ResultActions history(long roomId, String auth, String cursor) throws Exception {
		var request = get("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", auth);
		if (cursor != null) {
			request.param("cursor", cursor);
		}
		return mvc.perform(request);
	}

	private void join(long groupId, String leader, String member) throws Exception {
		var response = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId).header("Authorization", leader))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String token = JsonMapper.shared().readTree(response).path("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token).header("Authorization", member))
				.andExpect(status().isCreated());
	}

	private void send(long roomId, String auth, String content) throws Exception {
		mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", auth)
				.contentType("application/json").content(JsonMapper.shared().writeValueAsString(
						java.util.Map.of("clientMessageId", UUID.randomUUID(), "content", content))))
				.andExpect(status().isCreated());
	}

	private JsonNode body(ResultActions response) throws Exception {
		var result = response.andExpect(status().isOk()).andReturn().getResponse();
		return JsonMapper.shared().readTree(result.getContentAsString());
	}

	private long roomId(long groupId) {
		return jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id")
				.param("id", groupId).query(Long.class).single();
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}
}
