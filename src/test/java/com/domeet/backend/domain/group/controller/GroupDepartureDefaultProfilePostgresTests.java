package com.domeet.backend.domain.group.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GroupDepartureDefaultProfilePostgresTests extends GroupTestSupport {

	@Test
	void memberCanLeaveWithMatchingIntegrationEnabled() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
			.andExpect(status().isNoContent());

		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:groupId AND user_id=900000002 AND left_at IS NOT NULL")
				.param("groupId", groupId).query(Integer.class).single());
	}
}
