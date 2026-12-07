package com.domeet.backend.domain.group.controller;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupUpdatePostgresTests extends GroupTestSupport {

	@Test
	void groupLeaderReplacesGroupInformation() throws Exception {
		long groupId = seedGroup(900000001);
		var request = Map.of("name", "새 그룹", "description", "새 소개", "regionCode", "test-g34-dong", "interestIds", List.of(31001));

		mvc.perform(put("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken())
				.contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(request)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(groupId))
			.andExpect(jsonPath("$.name").value("새 그룹"))
			.andExpect(jsonPath("$.description").value("새 소개"))
			.andExpect(jsonPath("$.profileImageKey").value(nullValue()))
			.andExpect(jsonPath("$.region.code").value("test-g34-dong"))
			.andExpect(jsonPath("$.interests.length()").value(1))
			.andExpect(jsonPath("$.interests[0].id").value(31001));

		assertEquals("새 그룹", jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
		assertEquals(List.of((short) 31001), jdbc.sql("SELECT interest_id FROM group_interests WHERE group_id=:id ORDER BY interest_id")
				.param("id", groupId).query(Short.class).list());
	}

	@Test
	void nonLeaderCannotUpdateGroupInformation() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		var request = Map.of("name", "새 그룹", "regionCode", "test-g34-dong", "interestIds", List.of(31001));

		mvc.perform(put("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken())
				.contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(request)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("GROUP_UPDATE_FORBIDDEN"));

		assertEquals("기존 그룹", jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
	}
}
