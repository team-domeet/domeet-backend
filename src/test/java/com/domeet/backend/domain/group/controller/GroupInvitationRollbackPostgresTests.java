package com.domeet.backend.domain.group.controller;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupInvitationRollbackPostgresTests extends GroupTestSupport {

	@Test
	void doesNotConsumeInviteWhenEligibilityRejectsMember() throws Exception {
		long groupId = seedGroup(900000001);
		String token = issue(groupId);
		accept(token, 900000003).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("GROUP_JOIN_FORBIDDEN"));
		assertNotConsumed(token, groupId, 900000003);
	}

	@Test
	void rollsBackMembershipAndInviteConsumptionWhenLegacyGroupHasNoChatRoom() throws Exception {
		long groupId = seedGroup(900000001);
		String token = issue(groupId);
		accept(token, 900000002).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));
		assertNotConsumed(token, groupId, 900000002);
	}

	@Test
	void rollsBackMembershipAndInviteConsumptionWhenChatInsertFails() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		String token = issue(groupId);
		jdbc.sql("""
				INSERT INTO group_chat_members (chat_room_id,user_id,joined_at,created_at)
				SELECT id,900000002,statement_timestamp(),statement_timestamp() FROM group_chat_rooms WHERE group_id=:groupId
				""").param("groupId", groupId).update();
		accept(token, 900000002).andExpect(status().isInternalServerError());
		assertNotConsumed(token, groupId, 900000002);
	}

	private String issue(long groupId) throws Exception {
		var response = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return tools.jackson.databind.json.JsonMapper.shared().readTree(response).get("token").asString();
	}

	private org.springframework.test.web.servlet.ResultActions accept(String token, long userId) throws Exception {
		return mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", "Bearer " + sessions.issue(userId).accessToken()));
	}

	private void assertNotConsumed(String token, long groupId, long userId) throws Exception {
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=:userId AND left_at IS NULL")
				.param("groupId", groupId).param("userId", userId).query(Integer.class).single());
		String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_invitations WHERE token_hash=:hash AND used_at IS NOT NULL")
				.param("hash", hash).query(Integer.class).single());
	}
}
