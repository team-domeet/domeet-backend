package com.domeet.backend.domain.group.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"domeet.group.mock.allowed-user-ids=900000001,900000002", "domeet.group.mock.discovery-allow-all=true"})
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupDiscoveryPostgresTests extends GroupTestSupport {

	@Test
	void returnsActiveGroupCardsNewestFirstAndPagesWithStableCursor() throws Exception {
		long oldest = seedGroup(900000001);
		long newest = seedGroup(900000002);
		jdbc.sql("UPDATE groups SET name='Blue team' WHERE id=:id").param("id", oldest).update();
		jdbc.sql("UPDATE groups SET name='BLUE Team' WHERE id=:id").param("id", newest).update();
		jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:id,31001)").param("id", newest).update();
		jdbc.sql("UPDATE groups SET created_at='2026-01-01T00:00:00Z' WHERE id=:id").param("id", oldest).update();
		jdbc.sql("UPDATE groups SET created_at='2026-01-02T00:00:00Z' WHERE id=:id").param("id", newest).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();

		mvc.perform(get("/api/v1/groups").param("name", "blue").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.groups.length()").value(2)).andExpect(jsonPath("$.groups[0].id").value(newest))
				.andExpect(jsonPath("$.groups[0].memberCount").value(1))
				.andExpect(jsonPath("$.groups[0].interests[0].id").value(31001))
				.andExpect(jsonPath("$.nextCursor").doesNotExist());
	}

	@Test
	void rejectsMalformedCursorAndRequiresAuthentication() throws Exception {
		mvc.perform(get("/api/v1/groups").param("cursor", "bad"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
		mvc.perform(get("/api/v1/groups").param("cursor", "bad")
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void excludesDisbandedGroupsAndFiltersRegions() throws Exception {
		long visible = seedGroup(900000001);
		long disbanded = seedGroup(900000002);
		jdbc.sql("UPDATE regions SET is_active=false WHERE code='test-g34-dong'").update();
		jdbc.sql("UPDATE groups SET status='DISBANDED',disbanded_at=statement_timestamp() WHERE id=:id").param("id", disbanded).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-dong").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(visible));
		mvc.perform(get("/api/v1/groups").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].id").value(visible));
	}

	@Test
	void detailViewsRefreshAndRetainOnlyThirtyRecentGroups() throws Exception {
		var groupIds = new java.util.ArrayList<Long>();
		for (int i = 0; i < 31; i++) {
			groupIds.add(seedGroup(900000001));
		}
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		for (long groupId : groupIds) {
			mvc.perform(get("/api/v1/groups/{groupId}", groupId).header("Authorization", authorization))
					.andExpect(status().isOk());
		}
		assertEquals(30, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE user_id=900000003")
				.query(Integer.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE user_id=900000003 AND group_id=:id")
				.param("id", groupIds.getFirst()).query(Integer.class).single());
		mvc.perform(get("/api/v1/groups/{groupId}", groupIds.getLast()).header("Authorization", authorization))
				.andExpect(status().isOk());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE user_id=900000003 AND group_id=:id")
				.param("id", groupIds.getLast()).query(Integer.class).single());
		jdbc.sql("INSERT INTO recent_group_views(user_id,group_id,viewed_at) VALUES (900000003,:id,statement_timestamp()-interval '31 days') ON CONFLICT (user_id,group_id) DO UPDATE SET viewed_at=excluded.viewed_at")
				.param("id", groupIds.getFirst()).update();
		jdbc.sql("INSERT INTO recent_group_views(user_id,group_id,viewed_at) VALUES (900000004,:id,statement_timestamp()-interval '31 days')")
				.param("id", groupIds.getFirst()).update();
		mvc.perform(get("/api/v1/groups/{groupId}", groupIds.getLast()).header("Authorization", authorization))
				.andExpect(status().isOk());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE user_id=900000003 AND group_id=:id")
				.param("id", groupIds.getFirst()).query(Integer.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE user_id=900000004 AND group_id=:id")
				.param("id", groupIds.getFirst()).query(Integer.class).single());
	}

	@Test
	void returnsAtMostTwentyGroupsAndProvidesNextCursor() throws Exception {
		var groupIds = new java.util.ArrayList<Long>();
		for (int i = 0; i < 21; i++) {
			groupIds.add(seedGroup(900000001 + (i % 2)));
		}
		jdbc.sql("UPDATE groups SET created_at='2026-01-03T00:00:00Z' WHERE id IN (:ids)").param("ids", groupIds).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		var page = mvc.perform(get("/api/v1/groups").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(20))
				.andExpect(jsonPath("$.groups[0].id").value(groupIds.getLast()))
				.andExpect(jsonPath("$.nextCursor").isNotEmpty()).andReturn();
		String cursor = tools.jackson.databind.json.JsonMapper.shared().readTree(page.getResponse().getContentAsString())
				.path("nextCursor").asText();
		mvc.perform(get("/api/v1/groups").param("cursor", cursor).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(groupIds.getFirst()))
				.andExpect(jsonPath("$.nextCursor").doesNotExist());
	}
}
