package com.domeet.backend.domain.group.controller;

import java.util.UUID;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupInvitationIssuePostgresTests extends GroupTestSupport {

	@Test
	void issuesSevenDayHashedInviteOnlyForFormalLeader() throws Exception {
		long groupId = seedGroup(900000001);
		String token = "Bearer " + sessions.issue(900000001).accessToken();

		var response = mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId).header("Authorization", token))
				.andExpect(status().isCreated())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.matchesRegex("[A-Za-z0-9_-]{43}")))
				.andExpect(jsonPath("$.expiresAt").isString())
				.andReturn().getResponse().getContentAsString();
		String rawToken = tools.jackson.databind.json.JsonMapper.shared().readTree(response).get("token").asString();
		String storedHash = jdbc.sql("SELECT token_hash FROM group_invitations WHERE group_id=:groupId")
				.param("groupId", groupId).query(String.class).single().trim();
		String expectedHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8)));
		org.junit.jupiter.api.Assertions.assertEquals(expectedHash, storedHash);
		org.junit.jupiter.api.Assertions.assertNotEquals(rawToken, storedHash);
		org.junit.jupiter.api.Assertions.assertFalse(new com.domeet.backend.domain.group.dto.GroupInvitationResponse.Issued(rawToken,
				java.time.Instant.now()).toString().contains(rawToken));
		org.junit.jupiter.api.Assertions.assertFalse(new com.domeet.backend.domain.group.service.GroupInvitationService.InviteCreated(rawToken,
				java.time.Instant.now()).toString().contains(rawToken));
		long lifetimeMicros = jdbc.sql("SELECT (extract(epoch from expires_at-created_at)*1000000)::bigint FROM group_invitations WHERE group_id=:groupId")
				.param("groupId", groupId).query(Long.class).single();
		org.junit.jupiter.api.Assertions.assertEquals(604_800_000_000L, lifetimeMicros);
	}

	@Test
	void rejectsNonLeaderAndWithoutActiveSession() throws Exception {
		long groupId = seedGroup(900000001);
		mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("GROUP_INVITATION_ISSUE_FORBIDDEN"))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"));
		mvc.perform(post("/api/v1/groups/{groupId}/invitations", groupId))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"));
	}
}
