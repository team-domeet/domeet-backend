package com.domeet.backend.domain.group.controller;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002,900000003,900000007")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupInvitationAcceptPostgresTests extends GroupTestSupport {


	@Test
	void acceptsInviteOnlyAfterAuthenticatedExplicitRequest() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		String invitation = issue(groupId);
		var response = mvc.perform(post("/api/v1/group-invitations/{token}/accept", invitation)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.groupId").value(groupId))
				.andExpect(jsonPath("$.joinedAt").isString()).andReturn().getResponse().getContentAsString();
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002 AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
		accept(invitation, 900000002).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_INVITATION_ALREADY_USED"));
		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM group_chat_members cm
				JOIN group_chat_rooms r ON r.id=cm.chat_room_id
				JOIN group_members gm ON gm.group_id=r.group_id AND gm.user_id=cm.user_id
				WHERE r.group_id=:groupId AND cm.user_id=900000002 AND cm.left_at IS NULL
				  AND cm.joined_at=gm.joined_at
				""").param("groupId", groupId).query(Integer.class).single());
		String hash = hash(invitation);
		assertEquals(900000002L, jdbc.sql("SELECT used_by FROM group_invitations WHERE token_hash=:hash")
				.param("hash", hash).query(Long.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_invitations WHERE token_hash=:hash AND used_at IS NOT NULL")
				.param("hash", hash).query(Integer.class).single());
		assertEquals(groupId, tools.jackson.databind.json.JsonMapper.shared().readTree(response).get("groupId").asLong());
	}

	@Test
	void rejectsMissingSessionFullGroupDuplicateMembershipExpiredAndUsedInvites() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		String invitation = issue(groupId);
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", invitation))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
		accept(invitation, 900000001).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_ALREADY_MEMBER"));

		String used = issue(groupId);
		accept(used, 900000002).andExpect(status().isCreated());
		accept(used, 900000003).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_INVITATION_ALREADY_USED"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"));

		String expired = issue(groupId);
		jdbc.sql("UPDATE group_invitations SET created_at=statement_timestamp()-interval '8 days', expires_at=statement_timestamp()-interval '1 second' WHERE token_hash=:hash")
				.param("hash", hash(expired)).update();
		accept(expired, 900000003).andExpect(status().isGone()).andExpect(jsonPath("$.code").value("GROUP_INVITATION_EXPIRED"));

		long fullGroup = seedGroupWithChat(900000001);
		for (long user = 900000002; user <= 900000006; user++) {
			ensureUser(user);
			addMember(fullGroup, user);
		}
		ensureUser(900000007);
		accept(issue(fullGroup), 900000007).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_FULL"));
	}

	@Test
	void rejectsMembersOverFiveActiveGroupsAndNewlyEligiblePersonCanRejoinWithNewInvite() throws Exception {
		seedMemberships(5);
		long groupId = seedGroupWithChat(900000002);
		String overLimit = issue(groupId, 900000002);
		accept(overLimit, 900000001).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_LIMIT_EXCEEDED"));

		long freshGroup = seedGroupWithChat(900000001);
		String oldInvitation = issue(freshGroup);
		String oldUnusedInvitation = issue(freshGroup);
		String anotherOldInvitation = issue(freshGroup);
		accept(oldInvitation, 900000002).andExpect(status().isCreated());
		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", freshGroup)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isNoContent());
		accept(oldInvitation, 900000002).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_INVITATION_ALREADY_USED"));
		accept(oldUnusedInvitation, 900000002).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_INVITATION_REISSUE_REQUIRED"));
		accept(oldUnusedInvitation, 900000003).andExpect(status().isCreated());
		accept(issue(freshGroup), 900000002).andExpect(status().isCreated());
		accept(anotherOldInvitation, 900000002).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_ALREADY_MEMBER"));
		assertEquals(2, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002")
				.param("groupId", freshGroup).query(Integer.class).single());
		var activeStates = jdbc.sql("""
				SELECT m.left_at IS NULL FROM group_chat_members m
				JOIN group_chat_rooms r ON r.id=m.chat_room_id
				WHERE r.group_id=:groupId AND m.user_id=900000002 ORDER BY m.joined_at, m.id
				""").param("groupId", freshGroup).query(Boolean.class).list();
		assertEquals(java.util.List.of(false, true), activeStates);
	}

	private String issue(long groupId) throws Exception {
		return issue(groupId, 900000001);
	}

	private String issue(long groupId, long leaderId) throws Exception {
		var response = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", "Bearer " + sessions.issue(leaderId).accessToken()))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return tools.jackson.databind.json.JsonMapper.shared().readTree(response).get("token").asString();
	}

	private org.springframework.test.web.servlet.ResultActions accept(String token, long userId) throws Exception {
		return mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", "Bearer " + sessions.issue(userId).accessToken()));
	}

	private void ensureUser(long userId) {
		jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (:id,'ACTIVE') ON CONFLICT (id) DO NOTHING")
				.param("id", userId).update();
	}

	private String hash(String token) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
	}
}
