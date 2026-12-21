package com.domeet.backend.domain.group.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GroupInvitationDefaultProfilePostgresTests extends GroupTestSupport {

	@Test
	void requiresCompletedProfileAndAcceptsInvitationForEligibleMember() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		byte[] tokenBytes = new byte[32];
		new SecureRandom().nextBytes(tokenBytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
		String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		jdbc.sql("INSERT INTO group_invitations (group_id,inviter_user_id,token_hash,expires_at,created_at) VALUES (:groupId,900000001,:hash,statement_timestamp()+interval '7 days',statement_timestamp())")
				.param("groupId", groupId).param("hash", hash).update();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("GROUP_JOIN_FORBIDDEN"));
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002 AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_invitations WHERE token_hash=:hash AND used_at IS NOT NULL")
				.param("hash", hash).query(Integer.class).single());
		jdbc.sql("""
				INSERT INTO user_profiles(user_id,nickname,profile_image_key,gender,region_code,updated_at)
				VALUES (900000002,'member2','fixture','MALE','test-g34-dong',now())
				""").update();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.groupId").value(groupId));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002 AND left_at IS NULL")
				.param("groupId", groupId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM group_chat_members m JOIN group_chat_rooms r ON r.id=m.chat_room_id
				WHERE r.group_id=:groupId AND m.user_id=900000002 AND m.left_at IS NULL
				""").param("groupId", groupId).query(Integer.class).single());
	}
}
