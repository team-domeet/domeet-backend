package com.domeet.backend.domain.group.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
				.andExpect(jsonPath("$[1].profileImageKey").value("group/photo.jpg"));
	}

	@Test
	void reflectsInvitationAcceptanceAndDeparture() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		String leader = authorization(900000001);
		String member = authorization(900000002);
		list(member).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

		var issued = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", leader)).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String token = JsonMapper.shared().readTree(issued).get("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token).header("Authorization", member))
				.andExpect(status().isCreated());
		list(member).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].groupId").value(groupId));

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId).header("Authorization", member))
				.andExpect(status().isNoContent());
		list(member).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
		list(leader).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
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
