package com.domeet.backend.domain.group.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class ChatRoomListPostgresTests extends GroupTestSupport {
	@Test
	void listsOnlyActiveRoomsForTheAuthenticatedMember() throws Exception {
		long visible = seedGroupWithChat(900000001);
		long newer = seedGroupWithChat(900000001);
		long disbanded = seedGroupWithChat(900000001);
		seedGroupWithChat(900000002);
		jdbc.sql("UPDATE groups SET name='Chat group', profile_image_key='group/photo.jpg' WHERE id=:id")
				.param("id", visible).update();
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", disbanded).update();
		jdbc.sql("UPDATE group_chat_rooms SET created_at=statement_timestamp() WHERE group_id IN (:visible,:newer)")
				.param("visible", visible).param("newer", newer).update();
		long roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id")
				.param("id", visible).query(Long.class).single();

		list(authorization(900000001)).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].groupId").value(newer))
				.andExpect(jsonPath("$[1].roomId").value(roomId))
				.andExpect(jsonPath("$[1].groupId").value(visible))
				.andExpect(jsonPath("$[1].groupName").value("Chat group"))
				.andExpect(jsonPath("$[1].profileImageKey").value("group/photo.jpg"))
				.andExpect(jsonPath("$[1].unreadCount").value(0));
	}

	@Test
	void reflectsInvitationAcceptanceAndDeparture() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		String leader = authorization(900000001);
		String member = authorization(900000002);
		list(member).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
		list(leader).andExpect(status().isOk()).andExpect(jsonPath("$[0].participantCount").value(1));

		jdbc.sql("""
				INSERT INTO user_profiles (user_id,nickname,profile_image_key,gender,region_code,bio,updated_at)
				VALUES (900000002,'Member','profile/member.jpg','FEMALE','test-g34-dong','private bio',statement_timestamp())
				""").update();
		join(groupId, leader, member);
		list(member).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].groupId").value(groupId))
				.andExpect(jsonPath("$[0].participantCount").value(2))
				.andExpect(jsonPath("$[0].participants.length()").value(2))
				.andExpect(jsonPath("$[0].participants[0].nickname").value(nullValue()))
				.andExpect(jsonPath("$[0].participants[0].profileImageKey").value(nullValue()))
				.andExpect(jsonPath("$[0].participants[1].nickname").value("Member"))
				.andExpect(jsonPath("$[0].participants[1].profileImageKey").value("profile/member.jpg"))
				.andExpect(jsonPath("$[0].participants[1].bio").doesNotExist())
				.andExpect(jsonPath("$[0].participants[1].userId").doesNotExist());

		jdbc.sql("UPDATE users SET status='WITHDRAWN' WHERE id=900000002").update();
		list(leader).andExpect(status().isOk()).andExpect(jsonPath("$[0].participantCount").value(1))
				.andExpect(jsonPath("$[0].participants.length()").value(1));
		jdbc.sql("UPDATE users SET status='ACTIVE' WHERE id=900000002").update();

		leave(groupId, member);
		list(member).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
		list(leader).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].participantCount").value(1))
				.andExpect(jsonPath("$[0].participants.length()").value(1));

		join(groupId, leader, member);
		list(leader).andExpect(status().isOk()).andExpect(jsonPath("$[0].participantCount").value(2));
	}

	@Test
	void previewsNewestVisibleMessageAndSortsRoomsByItsTime() throws Exception {
		long olderRoom = roomId(seedGroupWithChat(900000001));
		long newerRoom = roomId(seedGroupWithChat(900000001));
		long emptyRoom = roomId(seedGroupWithChat(900000001));
		long first = insertMessage(olderRoom, 900000001, 900000001);
		long latest = insertMessage(olderRoom, 900000001, 900000001);
		long other = insertMessage(newerRoom, 900000001, 900000001);
		jdbc.sql("""
				UPDATE chat_messages
				SET content=CASE WHEN id=:latest THEN 'latest' ELSE 'earlier ID' END, created_at=statement_timestamp()
				WHERE id IN (:first,:latest)
				""").param("first", first).param("latest", latest).update();

		list(authorization(900000001)).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].roomId").value(olderRoom))
				.andExpect(jsonPath("$[0].lastMessagePreview").value("latest"))
				.andExpect(jsonPath("$[0].lastMessageAt").isString())
				.andExpect(jsonPath("$[1].roomId").value(newerRoom))
				.andExpect(jsonPath("$[2].roomId").value(emptyRoom))
				.andExpect(jsonPath("$[2].lastMessagePreview").value(nullValue()))
				.andExpect(jsonPath("$[2].lastMessageAt").value(nullValue()));

		jdbc.sql("UPDATE chat_messages SET created_at=(SELECT created_at FROM chat_messages WHERE id=:latest) WHERE id=:other")
				.param("latest", latest).param("other", other).update();
		list(authorization(900000001)).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].roomId").value(newerRoom))
				.andExpect(jsonPath("$[1].roomId").value(olderRoom));
	}

	@Test
	void countsOtherMembersMessagesFromCurrentParticipationAfterTheReadPosition() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		long otherGroup = seedGroupWithChat(900000002);
		long roomId = roomId(groupId);
		long otherRoomId = roomId(otherGroup);
		String leader = authorization(900000001);
		String member = authorization(900000002);
		insertMessage(roomId, 900000001, 900000001);
		join(groupId, leader, member);
		join(otherGroup, member, leader);
		insertMessage(otherRoomId, 900000001, 900000001);
		long first = insertMessage(roomId, 900000001, 900000002);
		insertMessage(roomId, 900000002, 900000002);
		long second = insertMessage(roomId, 900000001, 900000002);

		assertUnreadCount(member, roomId, 2);
		assertUnreadCount(member, otherRoomId, 1);
		markRead(member, roomId, first);
		assertUnreadCount(member, roomId, 1);
		markRead(member, roomId, second);
		assertUnreadCount(member, roomId, 0);

		leave(groupId, member);
		list(member).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
		join(groupId, leader, member);
		assertUnreadCount(member, roomId, 0);
		list(member).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].roomId").value(otherRoomId))
				.andExpect(jsonPath("$[1].roomId").value(roomId))
				.andExpect(jsonPath("$[1].lastMessagePreview").value(nullValue()))
				.andExpect(jsonPath("$[1].lastMessageAt").value(nullValue()));
		insertMessage(roomId, 900000001, 900000002);
		assertUnreadCount(member, roomId, 1);
		list(member).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].roomId").value(roomId))
				.andExpect(jsonPath("$[0].lastMessagePreview").value("text"));
	}

	private void join(long groupId, String leader, String member) throws Exception {
		var issued = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", leader)).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String token = JsonMapper.shared().readTree(issued).get("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token).header("Authorization", member))
				.andExpect(status().isCreated());
	}

	private void leave(long groupId, String member) throws Exception {
		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId).header("Authorization", member))
				.andExpect(status().isNoContent());
	}

	private long roomId(long groupId) {
		return jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id").param("id", groupId).query(Long.class).single();
	}

	private long insertMessage(long roomId, long senderId, long timestampUserId) {
		return jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id, sender_participant_id, client_message_id, content, created_at)
				SELECT sender.chat_room_id, sender.id, gen_random_uuid(), 'text', viewer.joined_at
				FROM group_chat_members sender JOIN group_chat_members viewer ON viewer.chat_room_id=sender.chat_room_id
				WHERE sender.chat_room_id=:roomId AND sender.user_id=:senderId AND sender.left_at IS NULL
				  AND viewer.user_id=:timestampUserId AND viewer.left_at IS NULL
				RETURNING id
				""").param("roomId", roomId).param("senderId", senderId).param("timestampUserId", timestampUserId)
				.query(Long.class).single();
	}

	private void markRead(String auth, long roomId, long messageId) throws Exception {
		mvc.perform(put("/api/v1/chat-rooms/{roomId}/read-position", roomId).header("Authorization", auth)
				.contentType("application/json").content("{\"messageId\":" + messageId + "}"))
				.andExpect(status().isNoContent());
	}

	private void assertUnreadCount(String auth, long roomId, int count) throws Exception {
		list(auth).andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.roomId == " + roomId + ")].unreadCount").value(contains(count)));
	}

	@Test
	void rejectsMissingAndRevokedAccessTokens() throws Exception {
		mvc.perform(get("/api/v1/chat-rooms")).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
		String authorization = authorization(900000001);
		sessions.logout(authorization);
		list(authorization).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}

	private ResultActions list(String authorization) throws Exception {
		return mvc.perform(get("/api/v1/chat-rooms").header("Authorization", authorization));
	}
}
