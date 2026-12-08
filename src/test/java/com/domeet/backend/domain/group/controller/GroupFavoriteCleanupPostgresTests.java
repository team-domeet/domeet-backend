package com.domeet.backend.domain.group.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupFavoriteCleanupPostgresTests extends GroupTestSupport {

	@Test
	void removesFavoriteRowsWhenGroupIsDisbanded() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("INSERT INTO favorite_groups (user_id,group_id) VALUES (900000002,:groupId)").param("groupId", groupId).update();

		mvc.perform(delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
				.andExpect(status().isNoContent());

		assertEquals(0, jdbc.sql("SELECT count(*) FROM favorite_groups WHERE group_id=:groupId")
				.param("groupId", groupId).query(Integer.class).single());
	}
}
