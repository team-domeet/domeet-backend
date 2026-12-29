package com.domeet.backend.domain.group.controller;

import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class ChatMessageDeletionPostgresTests extends GroupTestSupport {
	private static final long LEADER = 900000001;
	private static final long MEMBER = 900000002;
	private static final String DELETED_TEXT = "삭제된 메시지입니다.";
	@MockitoSpyBean
	private DatabaseClock clock;

	@Test
	void erasesContentWithoutChangingMessageOrderAndRejectsSendReplay() throws Exception {
		long group = seedGroupWithChat(LEADER);
		long room = roomId(group);
		String leader = auth(LEADER);
		String member = auth(MEMBER);
		join(group, leader, member);
		long older = send(room, leader, UUID.randomUUID());
		UUID key = UUID.randomUUID();
		long latest = send(room, leader, key);
		String previewPath = "/api/v1/chat-rooms";
		String historyPath = "/api/v1/chat-rooms/" + room + "/messages";
		String createdAt = JsonMapper.shared().readTree(mvc.perform(get(historyPath).header("Authorization", member))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].canDelete").value(false))
				.andReturn().getResponse().getContentAsString())
				.path("messages").get(0).path("createdAt").asString();
		remove(room, latest, member).andExpect(status().isForbidden());
		remove(room, latest, leader).andExpect(status().isNoContent());
		remove(room, latest, leader).andExpect(status().isNoContent());
		long otherRoom = roomId(seedGroupWithChat(LEADER));
		long other = send(otherRoom, leader, UUID.randomUUID());
		remove(otherRoom, other, leader).andExpect(status().isNoContent());
		mvc.perform(get(historyPath + "/sync").param("afterMessageId", Long.toString(latest))
						.param("knownMessageIds", latest + "," + older + "," + other).header("Authorization", member))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages").isEmpty())
				.andExpect(jsonPath("$.deletedMessageIds.length()").value(1))
				.andExpect(jsonPath("$.deletedMessageIds[0]").value(latest));
		mvc.perform(get(historyPath + "/sync").param("afterMessageId", Long.toString(latest))
						.param("knownMessageIds", "0").header("Authorization", member))
				.andExpect(status().isBadRequest());
		mvc.perform(get(historyPath + "/{messageId}", latest).header("Authorization", member))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		mvc.perform(get(historyPath + "/sync").param("afterMessageId", Long.toString(older)).header("Authorization", member))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].id").value(latest))
				.andExpect(jsonPath("$.messages[0].isMine").value(false))
				.andExpect(jsonPath("$.messages[0].deleted").value(true))
				.andExpect(jsonPath("$.messages[0].canDelete").value(false));
		mvc.perform(get(historyPath).header("Authorization", member)).andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].id").value(latest))
				.andExpect(jsonPath("$.messages[0].createdAt").value(createdAt))
				.andExpect(jsonPath("$.messages[0].content").value(DELETED_TEXT))
				.andExpect(jsonPath("$.messages[0].deleted").value(true))
				.andExpect(jsonPath("$.messages[0].canDelete").value(false))
				.andExpect(jsonPath("$.messages[1].id").value(older));
		mvc.perform(get(previewPath).header("Authorization", member)).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].lastMessagePreview").value(DELETED_TEXT))
				.andExpect(jsonPath("$[0].lastMessageAt").value(createdAt));
		sendRequest(room, leader, key).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_DELETED"));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM chat_messages WHERE id=:id AND is_deleted AND content IS NULL AND deleted_at IS NOT NULL")
				.param("id", latest).query(Integer.class).single());
	}

	@Test
	void enforcesInclusiveDeadlineAndDoesNotChangeDeletionTimeOnRetry() throws Exception {
		long room = roomId(seedGroupWithChat(LEADER));
		Instant now = clock.statementTime();
		doReturn(now).when(clock).statementTime();
		String leader = auth(LEADER);
		jdbc.sql("UPDATE group_chat_members SET joined_at=CAST(:now AS timestamptz)-interval '2 days' WHERE chat_room_id=:room")
				.param("now", java.sql.Timestamp.from(now)).param("room", room).update();
		long boundary = seedOldMessage(room, now.minusSeconds(86400));
		long expired = seedOldMessage(room, now.minusSeconds(86400).minusNanos(1000));
		mvc.perform(get("/api/v1/chat-rooms/{roomId}/messages", room).header("Authorization", leader))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].id").value(boundary))
				.andExpect(jsonPath("$.messages[0].isMine").value(true))
				.andExpect(jsonPath("$.messages[0].canDelete").value(true))
				.andExpect(jsonPath("$.messages[0].deleted").value(false))
				.andExpect(jsonPath("$.messages[1].id").value(expired))
				.andExpect(jsonPath("$.messages[1].isMine").value(true))
				.andExpect(jsonPath("$.messages[1].canDelete").value(false));
		remove(room, expired, leader).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_DELETE_EXPIRED"));
		remove(room, boundary, leader).andExpect(status().isNoContent());
		doReturn(now.plusSeconds(1)).when(clock).statementTime();
		remove(room, boundary, leader).andExpect(status().isNoContent());
		assertEquals(now, jdbc.sql("SELECT deleted_at FROM chat_messages WHERE id=:id").param("id", boundary)
				.query((rs, row) -> rs.getTimestamp(1).toInstant()).single());
	}

	@Test
	void rejectsNonParticipantsAndMessagesFromBeforeRejoin() throws Exception {
		long group = seedGroupWithChat(LEADER);
		long room = roomId(group);
		String leader = auth(LEADER);
		String member = auth(MEMBER);
		long message = send(room, leader, UUID.randomUUID());
		remove(room, message, member).andExpect(status().isNotFound());
		join(group, leader, member);
		long oldMessage = send(room, member, UUID.randomUUID());
		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", group).header("Authorization", member))
				.andExpect(status().isNoContent());
		remove(room, oldMessage, member).andExpect(status().isNotFound());
		join(group, leader, member);
		remove(room, oldMessage, member).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_NOT_FOUND"));
		remove(room, message, "Bearer invalid").andExpect(status().isUnauthorized());
	}

	private long seedOldMessage(long room, Instant time) {
		return jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id,sender_participant_id,client_message_id,content,created_at)
				SELECT chat_room_id,id,gen_random_uuid(),'text',:time FROM group_chat_members WHERE chat_room_id=:room
				RETURNING id
				""").param("room", room).param("time", java.sql.Timestamp.from(time)).query(Long.class).single();
	}

	private long send(long room, String auth, UUID key) throws Exception {
		return JsonMapper.shared().readTree(sendRequest(room, auth, key).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString()).path("id").asLong();
	}

	private ResultActions sendRequest(long room, String auth, UUID key) throws Exception {
		return mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", room).header("Authorization", auth)
				.contentType("application/json").content("{\"clientMessageId\":\"" + key + "\",\"content\":\"original\"}"));
	}

	private ResultActions remove(long room, long message, String auth) throws Exception {
		return mvc.perform(delete("/api/v1/chat-rooms/{roomId}/messages/{messageId}", room, message)
				.header("Authorization", auth));
	}

	private void join(long group, String leader, String member) throws Exception {
		String issued = mvc.perform(post("/api/v1/groups/{groupId}/invitations", group).header("Authorization", leader))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String token = JsonMapper.shared().readTree(issued).path("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token).header("Authorization", member))
				.andExpect(status().isCreated());
	}

	private long roomId(long group) {
		return jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id").param("id", group).query(Long.class).single();
	}

	private String auth(long user) {
		return "Bearer " + sessions.issue(user).accessToken();
	}
}
