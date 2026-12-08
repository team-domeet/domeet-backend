package com.domeet.backend.domain.group.controller;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class ChatReadPositionPostgresTests extends GroupTestSupport {
	private static final long LEADER = 900000001;
	private static final long MEMBER = 900000002;

	@Test
	void retainsTheLatestPositionOnConcurrentFirstUpdatesAndLateRetries() throws Exception {
		long room = roomId(seedGroupWithChat(LEADER));
		String auth = authorization(LEADER);
		long first = message(room);
		long second = message(room);
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var older = executor.submit(() -> markAfter(start, room, auth, first));
			var newer = executor.submit(() -> markAfter(start, room, auth, second));
			start.countDown();
			older.get(10, TimeUnit.SECONDS);
			newer.get(10, TimeUnit.SECONDS);
		}
		mark(room, auth, first).andExpect(status().isNoContent());
		mark(room, auth, second).andExpect(status().isNoContent());
		assertEquals(second, readMessageId(room, LEADER));

		long otherRoom = roomId(seedGroupWithChat(MEMBER));
		long otherMessage = message(otherRoom);
		mark(room, auth, otherMessage).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
				jdbc.sql("UPDATE chat_read_positions SET last_read_message_id=:id WHERE chat_room_id=:room")
						.param("id", otherMessage).param("room", room).update());
	}

	@Test
	void rejectsOldMessagesAndDoesNotCarryPositionAcrossRejoin() throws Exception {
		long group = seedGroupWithChat(LEADER);
		long room = roomId(group);
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);
		long preJoin = message(room);
		mark(room, member, preJoin).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAT_ROOM_NOT_FOUND"));
		join(group, leader, member);
		mark(room, member, preJoin).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		long firstParticipation = send(room, leader, "first participation");
		mark(room, member, firstParticipation).andExpect(status().isNoContent());

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", group).header("Authorization", member))
				.andExpect(status().isNoContent());
		mark(room, member, firstParticipation).andExpect(status().isNotFound());
		join(group, leader, member);
		assertEquals(0, jdbc.sql("""
				SELECT count(*) FROM chat_read_positions p JOIN group_chat_members m ON m.id=p.participant_id
				WHERE p.chat_room_id=:room AND m.user_id=:user AND m.left_at IS NULL
				""").param("room", room).param("user", MEMBER).query(Integer.class).single());
		mark(room, member, firstParticipation).andExpect(status().isNotFound());
		long newMessage = send(room, leader, "second participation");
		mark(room, member, newMessage).andExpect(status().isNoContent());
		assertEquals(newMessage, readMessageId(room, MEMBER));
	}

	@Test
	void rejectsInvalidInputSessionsAndDisbandedGroups() throws Exception {
		long group = seedGroupWithChat(LEADER);
		long room = roomId(group);
		long message = message(room);
		String leader = authorization(LEADER);
		mark(room, leader, 0).andExpect(status().isBadRequest());
		mark(room, "Bearer invalid", message).andExpect(status().isUnauthorized());
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", group).update();
		mark(room, leader, message).andExpect(status().isNotFound());
	}

	private Void markAfter(CountDownLatch start, long room, String auth, long message) throws Exception {
		if (!start.await(5, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Timed out waiting for concurrent read updates");
		}
		mark(room, auth, message).andExpect(status().isNoContent());
		return null;
	}

	private ResultActions mark(long room, String auth, long message) throws Exception {
		return mvc.perform(put("/api/v1/chat-rooms/{roomId}/read-position", room).header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON).content("{\"messageId\":" + message + "}"));
	}

	private long message(long room) {
		return jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id,sender_participant_id,client_message_id,content,created_at)
				SELECT chat_room_id,id,gen_random_uuid(),'text',joined_at FROM group_chat_members WHERE chat_room_id=:room
				RETURNING id
				""").param("room", room).query(Long.class).single();
	}

	private long send(long room, String auth, String content) throws Exception {
		var result = mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", room).header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON).content(JsonMapper.shared().writeValueAsString(
						java.util.Map.of("clientMessageId", java.util.UUID.randomUUID(), "content", content))))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonMapper.shared().readTree(result).path("id").asLong();
	}

	private void join(long group, String leader, String member) throws Exception {
		var result = mvc.perform(post("/api/v1/groups/{groupId}/invitations", group).header("Authorization", leader))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String token = JsonMapper.shared().readTree(result).path("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token).header("Authorization", member))
				.andExpect(status().isCreated());
	}

	private long readMessageId(long room, long user) {
		return jdbc.sql("""
				SELECT p.last_read_message_id FROM chat_read_positions p JOIN group_chat_members m ON m.id=p.participant_id
				WHERE p.chat_room_id=:room AND m.user_id=:user AND m.left_at IS NULL
				""").param("room", room).param("user", user).query(Long.class).single();
	}

	private long roomId(long group) {
		return jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id").param("id", group).query(Long.class).single();
	}

	private String authorization(long user) {
		return "Bearer " + sessions.issue(user).accessToken();
	}
}
