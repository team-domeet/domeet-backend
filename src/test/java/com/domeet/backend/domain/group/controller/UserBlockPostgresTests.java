package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.user.repository.UserBlockRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"domeet.group.mock.allowed-user-ids=900000001,900000002",
		"domeet.signup.photo-directory="
})
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class UserBlockPostgresTests extends GroupTestSupport {
	private static final long LEADER = 900000001;
	private static final long MEMBER = 900000002;
	private static final long VIEWER = 900000003;

	@Autowired
	private UserBlockRepository blocks;

	@Test
	void blocksIdempotentlyListsNewestFirstAndUnblocks() throws Exception {
		String viewer = authorization(VIEWER);
		jdbc.sql("INSERT INTO user_profiles (user_id,nickname,profile_image_key,gender,region_code,updated_at) VALUES (:id,'차단대상','test/profile.jpg','MALE','test-g34-dong',statement_timestamp())")
				.param("id", LEADER).update();

		block(viewer, LEADER).andExpect(status().isNoContent());
		block(viewer, LEADER).andExpect(status().isNoContent());
		block(viewer, MEMBER).andExpect(status().isNoContent());
		jdbc.sql("UPDATE user_blocks SET created_at='2026-01-01T00:00:00Z' WHERE blocked_user_id=:id")
				.param("id", LEADER).update();

		mvc.perform(get("/api/v1/users/me/blocks").header("Authorization", viewer))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.users.length()").value(2))
				.andExpect(jsonPath("$.users[0].userId").value(MEMBER))
				.andExpect(jsonPath("$.users[0].nickname").doesNotExist())
				.andExpect(jsonPath("$.users[1].userId").value(LEADER))
				.andExpect(jsonPath("$.users[1].nickname").value("차단대상"));

		mvc.perform(delete("/api/v1/users/me/blocks/{id}", LEADER).header("Authorization", viewer))
				.andExpect(status().isNoContent());
		mvc.perform(delete("/api/v1/users/me/blocks/{id}", LEADER).header("Authorization", viewer))
				.andExpect(status().isNoContent());
		assertEquals(1, blockCount(VIEWER));
	}

	@Test
	void rejectsSelfMissingTargetInvalidBodyAndMissingSession() throws Exception {
		String viewer = authorization(VIEWER);
		block(viewer, VIEWER).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("USER_BLOCK_SELF_NOT_ALLOWED"));
		block(viewer, 899999999L).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_BLOCK_TARGET_NOT_FOUND"));
		mvc.perform(post("/api/v1/users/me/blocks").header("Authorization", viewer)
				.contentType("application/json").content("{\"targetUserId\":0}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/v1/users/me/blocks").contentType("application/json")
				.content("{\"targetUserId\":" + LEADER + "}"))
				.andExpect(status().isUnauthorized());
		assertEquals(0, blockCount(VIEWER));
	}

	@Test
	void hidesGroupsWithABlockRelationInEitherDirectionFromDiscovery() throws Exception {
		long groupId = seedGroup(LEADER);
		jdbc.sql("UPDATE groups SET name='차단 확인 그룹' WHERE id=:id").param("id", groupId).update();
		String viewer = authorization(VIEWER);

		discover(viewer).andExpect(jsonPath("$.groups.length()").value(1));
		block(viewer, LEADER).andExpect(status().isNoContent());
		discover(viewer).andExpect(jsonPath("$.groups.length()").value(0));
		mvc.perform(delete("/api/v1/users/me/blocks/{id}", LEADER).header("Authorization", viewer))
				.andExpect(status().isNoContent());
		discover(viewer).andExpect(jsonPath("$.groups.length()").value(1));

		block(authorization(LEADER), VIEWER).andExpect(status().isNoContent());
		discover(viewer).andExpect(jsonPath("$.groups.length()").value(0));
	}

	@Test
	void detectsBlockRelationsBetweenCurrentMembersOfTwoGroups() {
		long first = seedGroup(LEADER);
		long second = seedGroup(VIEWER);
		jdbc.sql("INSERT INTO group_members (group_id,user_id,joined_at,left_at,leave_reason) VALUES (:id,:user,statement_timestamp()-interval '1 second',statement_timestamp(),'LEFT')")
				.param("id", second).param("user", MEMBER).update();
		jdbc.sql("INSERT INTO user_blocks (blocker_user_id,blocked_user_id) VALUES (:blocker,:blocked)")
				.param("blocker", LEADER).param("blocked", MEMBER).update();

		assertFalse(blocks.existsBetweenGroups(first, second));
		jdbc.sql("INSERT INTO user_blocks (blocker_user_id,blocked_user_id) VALUES (:blocker,:blocked)")
				.param("blocker", VIEWER).param("blocked", LEADER).update();
		assertTrue(blocks.existsBetweenGroups(first, second));
		assertTrue(blocks.existsBetweenGroups(second, first));
	}

	@Test
	void masksMessagesFromBlockedSendersOnlyForTheBlocker() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id")
				.param("id", groupId).query(Long.class).single();
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);
		join(groupId, leader, member);
		long message = send(roomId, leader, "보이면 안 되는 메시지");
		block(member, LEADER).andExpect(status().isNoContent());

		mvc.perform(get("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", member))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].id").value(message))
				.andExpect(jsonPath("$.messages[0].senderUserId").value(LEADER))
				.andExpect(jsonPath("$.messages[0].isMine").value(false))
				.andExpect(jsonPath("$.messages[0].senderBlocked").value(true))
				.andExpect(jsonPath("$.messages[0].content").value(""));
		mvc.perform(get("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", leader))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.messages[0].isMine").value(true))
				.andExpect(jsonPath("$.messages[0].senderBlocked").value(false))
				.andExpect(jsonPath("$.messages[0].content").value("보이면 안 되는 메시지"));
		mvc.perform(get("/api/v1/chat-rooms/{roomId}/messages/{messageId}", roomId, message).header("Authorization", member))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content").value(""));
	}

	@Test
	void skipsNewMessageNotificationsForRecipientsWhoBlockedTheSender() throws Exception {
		long groupId = seedGroupWithChat(LEADER);
		long roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id")
				.param("id", groupId).query(Long.class).single();
		String leader = authorization(LEADER);
		String member = authorization(MEMBER);
		join(groupId, leader, member);
		jdbc.sql("DELETE FROM notifications WHERE user_id=:id").param("id", MEMBER).update();
		send(roomId, leader, "차단 전 메시지");
		assertEquals(1, chatNotificationCount(MEMBER));

		block(member, LEADER).andExpect(status().isNoContent());
		send(roomId, leader, "알림 없이 보낸 메시지");

		assertEquals(1, chatNotificationCount(MEMBER));
	}

	private org.springframework.test.web.servlet.ResultActions block(String auth, long target) throws Exception {
		return mvc.perform(post("/api/v1/users/me/blocks").header("Authorization", auth)
				.contentType("application/json").content("{\"targetUserId\":" + target + "}"));
	}

	private org.springframework.test.web.servlet.ResultActions discover(String auth) throws Exception {
		return mvc.perform(get("/api/v1/groups").param("name", "차단 확인").header("Authorization", auth))
				.andExpect(status().isOk());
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

	private int chatNotificationCount(long userId) {
		return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id=:id AND type='CHAT_NEW_MESSAGE'")
				.param("id", userId).query(Integer.class).single();
	}

	private int blockCount(long blocker) {
		return jdbc.sql("SELECT count(*) FROM user_blocks WHERE blocker_user_id=:id")
				.param("id", blocker).query(Integer.class).single();
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}
}
