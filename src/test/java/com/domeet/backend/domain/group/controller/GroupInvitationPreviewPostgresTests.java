package com.domeet.backend.domain.group.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupInvitationPreviewPostgresTests extends GroupTestSupport {

	@Test
	void previewsValidInviteWithoutAuthenticationAndWithoutMemberData() throws Exception {
		long groupId = seedGroup(900000001);
		String token = createInvitation(groupId, "ACTIVE", "future");
		var response = mvc.perform(get("/api/v1/group-invitations/{token}", token))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.groupId").value(groupId)).andExpect(jsonPath("$.groupName").value("기존 그룹"))
				.andExpect(jsonPath("$.memberCount").value(1)).andExpect(jsonPath("$.expiresAt").isString())
				.andReturn().getResponse().getContentAsString();
		JsonNode body = JsonMapper.shared().readTree(response);
		assertEquals(Set.of("groupId", "groupName", "profileImageKey", "memberCount", "expiresAt"), fieldNames(body));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
	}

	@Test
	void distinguishesInvalidExpiredUsedAndDisbandedInvites() throws Exception {
		long activeGroup = seedGroup(900000001);
		String expired = createInvitation(activeGroup, "ACTIVE", "expired");
		String used = createInvitation(activeGroup, "ACTIVE", "used");
		long disbandedGroup = seedGroup(900000002);
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", disbandedGroup).update();
		String disbanded = createInvitation(disbandedGroup, "DISBANDED", "future");
		mvc.perform(get("/api/v1/group-invitations/{token}", "not-a-valid-capability"))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("GROUP_INVITATION_NOT_FOUND"))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"));
		mvc.perform(get("/api/v1/group-invitations/{token}", expired))
				.andExpect(status().isGone()).andExpect(jsonPath("$.code").value("GROUP_INVITATION_EXPIRED"))
				.andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(get("/api/v1/group-invitations/{token}", used))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_INVITATION_ALREADY_USED"));
		mvc.perform(get("/api/v1/group-invitations/{token}", disbanded))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
	}

	@Test
	void returnsGroupFullForPreviewWithoutJoiningOrReservingASeat() throws Exception {
		long fullGroup = seedGroup(900000001);
		for (long userId = 900000004; userId <= 900000008; userId++) {
			jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (:id,'ACTIVE') ON CONFLICT (id) DO NOTHING")
					.param("id", userId).update();
			addMember(fullGroup, userId);
		}
		String token = createInvitation(fullGroup, "ACTIVE", "future");

		mvc.perform(get("/api/v1/group-invitations/{token}", token))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_FULL"))
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"));
		assertEquals(6, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND left_at IS NULL")
				.param("groupId", fullGroup).query(Integer.class).single());
	}

	private String createInvitation(long groupId, String groupStatus, String expiry) throws Exception {
		byte[] bytes = UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOf(bytes, 32));
		String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		String createdAt = "expired".equals(expiry) ? "statement_timestamp()-interval '8 days'" : "statement_timestamp()";
		String expires = "expired".equals(expiry) ? "statement_timestamp()-interval '1 day'" : "statement_timestamp()+interval '1 day'";
		String usedBy = "used".equals(expiry) ? "900000003" : "NULL";
		String usedAt = "used".equals(expiry) ? "statement_timestamp()" : "NULL";
		jdbc.sql("INSERT INTO group_invitations (group_id,inviter_user_id,token_hash,expires_at,used_by,used_at,created_at) VALUES (:groupId,900000001,:hash," + expires + "," + usedBy + "," + usedAt + "," + createdAt + ")")
				.param("groupId", groupId).param("hash", hash).update();
		return token;
	}

	private Set<String> fieldNames(JsonNode node) {
		Set<String> names = new TreeSet<>();
		node.propertyNames().forEach(names::add);
		return names;
	}
}
