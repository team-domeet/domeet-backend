package com.domeet.backend.domain.group.controller;

import java.util.List;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GroupUpdateUnavailablePostgresTests extends GroupTestSupport {
	@Test
	void unavailableVoteUpdateIntegrationRollsBackGroupInformation() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("INSERT INTO group_interests (group_id,interest_id) VALUES (:groupId,31002)").param("groupId", groupId).update();
		var request = new LinkedHashMap<String, Object>();
		request.put("name", "새 그룹");
		request.put("description", null);
		request.put("profileImageKey", null);
		request.put("regionCode", "test-g34-dong");
		request.put("interestIds", List.of(31001));

		mvc.perform(put("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken())
				.contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(request)))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));

		assertEquals("기존 그룹", jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
		assertEquals(List.of((short) 31002), jdbc.sql("SELECT interest_id FROM group_interests WHERE group_id=:id")
				.param("id", groupId).query(Short.class).list());
	}
}
