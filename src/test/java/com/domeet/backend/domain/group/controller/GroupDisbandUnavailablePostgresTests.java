package com.domeet.backend.domain.group.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GroupDisbandUnavailablePostgresTests extends GroupTestSupport {

	@Test
	void rollsBackLastMembershipAndGroupStatusWhenDisbandmentEffectsAreUnavailable() throws Exception {
		long groupId = seedGroup(900000001);

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
			.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));

		assertEquals("ACTIVE", jdbc.sql("SELECT status FROM groups WHERE id=:groupId").param("groupId", groupId).query(String.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000001 AND left_at IS NOT NULL")
				.param("groupId", groupId).query(Integer.class).single());
	}
}
