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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"domeet.group.mock.allowed-user-ids=900000001,900000002",
		"domeet.signup.photo-directory="
})
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class ChatMessageHistoryPostgresTests extends GroupTestSupport {
	private static final long LEADER = 900000001;
	private static final long MEMBER = 900000002;

	@Test
	void withdrawalTransfersLeadershipAndHidesTheAuthorOfExistingMessages() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);
		join(groupId, leader, member);
		long message = send(roomId, leader, "withdrawn author message");
		mvc.perform(put("/api/v1/chat-rooms/{roomId}/push-settings", roomId).header("Authorization", leader)
				.contentType("application/json").content("{\"pushMuted\":true}")).andExpect(status().isNoContent());
		mvc.perform(put("/api/v1/notifications/push-settings").header("Authorization", leader)
				.contentType("application/json").content("{\"pushEnabled\":false}")).andExpect(status().isNoContent());

		mvc.perform(delete("/api/v1/users/me").header("Authorization", leader))
				.andExpect(status().isNoContent());

		assertEquals(MEMBER, jdbc.sql("SELECT leader_user_id FROM groups WHERE id=:id")
				.param("id", groupId).query(Long.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM chat_notification_settings WHERE user_id=:id")
				.param("id", LEADER).query(Integer.class).single());
		assertTrue(jdbc.sql("SELECT push_enabled FROM users WHERE id=:id").param("id", LEADER).query(Boolean.class).single());
		var entry = body(history(roomId, member, null)).path("messages").get(0);
		assertEquals(message, entry.path("id").asLong());
		assertTrue(entry.path("senderUserId").isNull());
		assertTrue(entry.path("isMine").isBoolean() && !entry.path("isMine").asBoolean());
		assertEquals("withdrawn author message", entry.path("content").asText());
	}

	@Test
	void withdrawalOfTheLastMemberClosesTheGroupAndRedactsMessages() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long room = roomId(groupId);
		String authorization = authorization(LEADER);
		long message = send(room, authorization, "last member message");

		mvc.perform(delete("/api/v1/users/me").header("Authorization", authorization))
				.andExpect(status().isNoContent());

		assertEquals("DISBANDED", jdbc.sql("SELECT status FROM groups WHERE id=:id")
				.param("id", groupId).query(String.class).single());
		assertTrue(jdbc.sql("SELECT is_deleted FROM chat_messages WHERE id=:id")
				.param("id", message).query(Boolean.class).single());
	}

	@Test
	void searchesLiteralTextAndRechecksAccessWhenOpeningTheSource() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);
		long earlier = send(roomId, leader, "prior % text");
		join(groupId, leader, member);
		send(roomId, leader, "unrelated text");
		long visible = send(roomId, leader, "current % text");
		var search = "/api/v1/chat-rooms/{roomId}/messages/search";
		var source = "/api/v1/chat-rooms/{roomId}/messages/{messageId}";

		mvc.perform(get(search, roomId).header("Authorization", member).param("keyword", " % "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages.length()").value(1))
				.andExpect(jsonPath("$.messages[0].isMine").value(false))
				.andExpect(jsonPath("$.messages[0].id").value(visible));
		mvc.perform(get(source, roomId, visible).header("Authorization", member))
				.andExpect(status().isOk()).andExpect(jsonPath("$.isMine").value(false))
				.andExpect(jsonPath("$.content").value("current % text"));
		mvc.perform(get(source, roomId, earlier).header("Authorization", member))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		mvc.perform(delete(source, roomId, visible).header("Authorization", leader)).andExpect(status().isNoContent());
		mvc.perform(get(search, roomId).header("Authorization", member).param("keyword", "%"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.messages").isEmpty());
		mvc.perform(get(source, roomId, visible).header("Authorization", member))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", groupId).update();
		mvc.perform(get(search, roomId).header("Authorization", member).param("keyword", "%"))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHAT_ROOM_NOT_FOUND"));
	}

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
		var search = "/api/v1/chat-rooms/{roomId}/messages/search";
		assertEquals(first, body(mvc.perform(get(search, roomId).header("Authorization", leader).param("keyword", "MESSAGE"))));
		JsonNode second = body(history(roomId, leader, cursor));
		assertEquals(second, body(mvc.perform(get(search, roomId).header("Authorization", leader)
				.param("keyword", "message").param("cursor", cursor))));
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
				assertEquals(0, message.path("unreadParticipantCount").asLong());
				previous = id;
			}
		}
		assertEquals(35, ids.size());
		long otherRoom = roomId(seedGroupWithChat(LEADER));
		history(otherRoom, leader, cursor).andExpect(status().isBadRequest());
		long anchor = second.path("messages").get(4).path("id").asLong();
		JsonNode recovered = body(sync(roomId, leader, anchor));
		assertEquals(30, recovered.path("messages").size());
		long next = recovered.path("nextAfterMessageId").asLong();
		JsonNode remainder = body(sync(roomId, leader, next));
		assertEquals(4, remainder.path("messages").size());
		assertTrue(remainder.path("nextAfterMessageId").isNull());
		for (JsonNode page : java.util.List.of(recovered, remainder)) {
			for (JsonNode message : page.path("messages")) {
				long id = message.path("id").asLong();
				assertTrue(id > anchor);
				assertTrue(ids.remove(id));
				anchor = id;
			}
		}
		assertEquals(1, ids.size());
		sync(roomId, leader, anchor).andExpect(status().isOk()).andExpect(jsonPath("$.messages").isEmpty());
		sync(otherRoom, leader, anchor).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		sync(roomId, leader, 0).andExpect(status().isBadRequest());
	}

	@Test
	void hidesMessagesFromBeforeTheCurrentParticipation() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);

		send(roomId, leader, "before first join");
		join(groupId, leader, member);
		long oldAnchor = send(roomId, leader, "first participation");
		history(roomId, member, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages.length()").value(1))
				.andExpect(jsonPath("$.messages[0].content").value("first participation"));

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId).header("Authorization", member))
				.andExpect(status().isNoContent());
		history(roomId, member, null).andExpect(status().isNotFound());
		sync(roomId, member, oldAnchor).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAT_ROOM_NOT_FOUND"));
		send(roomId, leader, "while absent");
		join(groupId, leader, member);
		long newAnchor = send(roomId, leader, "after rejoin");
		history(roomId, member, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages.length()").value(1))
				.andExpect(jsonPath("$.messages[0].content").value("after rejoin"));
		sync(roomId, member, oldAnchor).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		long deleted = send(roomId, leader, "removed content");
		mvc.perform(delete("/api/v1/chat-rooms/{roomId}/messages/{messageId}", roomId, deleted)
				.header("Authorization", leader)).andExpect(status().isNoContent());
		sync(roomId, member, newAnchor).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].id").value(deleted))
				.andExpect(jsonPath("$.messages[0].content").value("삭제된 메시지입니다."));
	}

	@Test
	void reportsTheFirstUnreadMessageEvenBeforeTheLatestPage() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);
		send(roomId, leader, "before join");
		join(groupId, leader, member);
		send(roomId, member, "own message");
		long firstUnread = send(roomId, leader, "first unread");
		var later = jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id, sender_participant_id, client_message_id, content, created_at)
				SELECT p.chat_room_id, p.id, gen_random_uuid(), 'later', statement_timestamp() + interval '1 second'
				FROM group_chat_members p CROSS JOIN generate_series(1, 30)
				WHERE p.chat_room_id=:room AND p.user_id=:leader
				RETURNING id
				""").param("room", roomId).param("leader", LEADER).query(Long.class).list();

		history(roomId, member, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages.length()").value(30))
				.andExpect(jsonPath("$.firstUnreadMessageId").value(firstUnread));
		markRead(roomId, member, firstUnread);
		history(roomId, member, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.firstUnreadMessageId").value(java.util.Collections.min(later)));
		markRead(roomId, member, java.util.Collections.max(later));
		history(roomId, member, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.firstUnreadMessageId").doesNotExist());
	}

	@Test
	void countsHistoricalRecipientsAndUsesTheirOwnReadPositions() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);

		send(roomId, leader, "before join");
		join(groupId, leader, member);
		var tiedMessages = jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id, sender_participant_id, client_message_id, content, created_at)
				SELECT sender.chat_room_id, sender.id, gen_random_uuid(), 'tied message ' || n, viewer.joined_at
				FROM group_chat_members sender JOIN group_chat_members viewer ON viewer.chat_room_id=sender.chat_room_id
				CROSS JOIN generate_series(1, 2) n
				WHERE sender.chat_room_id=:room AND sender.user_id=:leader AND viewer.user_id=:member
				RETURNING id
				""").param("room", roomId).param("leader", LEADER).param("member", MEMBER).query(Long.class).list();
		long firstId = Math.min(tiedMessages.get(0), tiedMessages.get(1));
		long secondId = Math.max(tiedMessages.get(0), tiedMessages.get(1));

		history(roomId, leader, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].unreadParticipantCount").value(1))
				.andExpect(jsonPath("$.messages[1].unreadParticipantCount").value(1))
				.andExpect(jsonPath("$.messages[2].unreadParticipantCount").value(0));
		markRead(roomId, member, firstId);
		history(roomId, leader, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].id").value(secondId))
				.andExpect(jsonPath("$.messages[0].unreadParticipantCount").value(1))
				.andExpect(jsonPath("$.messages[1].id").value(firstId))
				.andExpect(jsonPath("$.messages[1].unreadParticipantCount").value(0));

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId).header("Authorization", member))
				.andExpect(status().isNoContent());
		send(roomId, leader, "while absent");
		join(groupId, leader, member);
		long afterRejoin = send(roomId, leader, "after rejoin");
		markRead(roomId, member, afterRejoin);
		history(roomId, leader, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].unreadParticipantCount").value(0))
				.andExpect(jsonPath("$.messages[1].unreadParticipantCount").value(0))
				.andExpect(jsonPath("$.messages[2].unreadParticipantCount").value(1))
				.andExpect(jsonPath("$.messages[3].unreadParticipantCount").value(0));
	}

	@Test
	void distinguishesEmptyHistoryFromDeniedAccess() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = roomId(groupId);
		String leader = authorization(LEADER);
		mvc.perform(delete("/api/v1/chat-rooms/{roomId}/participants/me", roomId).header("Authorization", leader))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHAT_ROOM_LEAVE_UNSUPPORTED"));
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

	private ResultActions sync(long roomId, String auth, long afterMessageId) throws Exception {
		return mvc.perform(get("/api/v1/chat-rooms/{roomId}/messages/sync", roomId)
				.header("Authorization", auth).param("afterMessageId", Long.toString(afterMessageId)));
	}

	private void join(long groupId, String leader, String member) throws Exception {
		var response = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId).header("Authorization", leader))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String token = JsonMapper.shared().readTree(response).path("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token).header("Authorization", member))
				.andExpect(status().isCreated());
	}

	private long send(long roomId, String auth, String content) throws Exception {
		var result = mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", auth)
				.contentType("application/json").content(JsonMapper.shared().writeValueAsString(
						java.util.Map.of("clientMessageId", UUID.randomUUID(), "content", content))))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonMapper.shared().readTree(result).path("id").asLong();
	}

	private void markRead(long roomId, String auth, long messageId) throws Exception {
		mvc.perform(put("/api/v1/chat-rooms/{roomId}/read-position", roomId).header("Authorization", auth)
				.contentType("application/json").content("{\"messageId\":" + messageId + "}"))
				.andExpect(status().isNoContent());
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
