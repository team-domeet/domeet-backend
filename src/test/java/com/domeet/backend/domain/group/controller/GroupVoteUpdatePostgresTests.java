package com.domeet.backend.domain.group.controller;

import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GroupVoteUpdatePostgresTests extends GroupTestSupport {
	@Test
	@Transactional
	void updatesOncePerChangeWithoutResettingActiveVote() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("INSERT INTO group_interests (group_id,interest_id) VALUES (:groupId,31002)").param("groupId", groupId).update();
		var request = new LinkedHashMap<String, Object>();
		request.put("name", "새 그룹");
		request.put("description", null);
		request.put("profileImageKey", null);
		request.put("regionCode", "test-g34-dong");
		request.put("interestIds", List.of(31001));

		long other = seedGroup(900000002);
		long match = jdbc.sql("""
				INSERT INTO match_requests (requester_group_id,target_group_id,requested_by,status,started_at,expires_at)
				VALUES (:a,:b,900000001,'VOTING',statement_timestamp(),statement_timestamp()+interval '24 hours') RETURNING id
				""").param("a", groupId).param("b", other).query(Long.class).single();
		jdbc.sql("INSERT INTO match_vote_groups (match_request_id,group_id,status) VALUES (:id,:a,'VOTING'),(:id,:b,'VOTING')")
				.param("id", match).param("a", groupId).param("b", other).update();
		jdbc.sql("""
				INSERT INTO match_vote_eligibilities (match_vote_group_id,group_member_id,user_id,is_eligible)
				SELECT v.id,m.id,m.user_id,true FROM match_vote_groups v JOIN group_members m ON m.group_id=v.group_id
				WHERE v.match_request_id=:id
				""").param("id", match).update();
		var deadline = jdbc.sql("SELECT expires_at FROM match_requests WHERE id=:id").param("id", match)
				.query(java.time.Instant.class).single();
		var auth = "Bearer " + sessions.issue(900000001).accessToken();
		for (String name : List.of("새 그룹", "새 그룹", "다른 그룹")) {
			request.put("name", name);
			mvc.perform(put("/api/v1/groups/{groupId}", groupId)
					.header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
					.content(JsonMapper.shared().writeValueAsString(request)))
					.andExpect(status().isOk()).andExpect(jsonPath("$.name").value(name));
		}
		assertEquals(List.of(900000001L, 900000001L, 900000002L, 900000002L), jdbc.sql("""
				SELECT user_id FROM notifications WHERE type='MATCH_GROUP_UPDATED'
				AND target_type='MATCH_REQUEST' AND target_id=:id ORDER BY user_id
				""").param("id", match).query(Long.class).list());
		mvc.perform(get("/api/v1/match-requests/{id}/vote-status", match).header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].groupName").value("다른 그룹"));
		assertEquals(deadline, jdbc.sql("SELECT expires_at FROM match_requests WHERE id=:id AND status='VOTING'")
				.param("id", match).query(java.time.Instant.class).single());
	}

	@Test
	void managementOnlyExposesCandidatesToLeader() throws Exception {
		long id = seedGroup(900000001);
		addMember(id, 900000002);
		String path = "/api/v1/groups/{id}/management";
		mvc.perform(get(path, id).header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.canManage").value(true))
				.andExpect(jsonPath("$.isLeader").value(true)).andExpect(jsonPath("$.candidates[0].userId").value(900000002));
		mvc.perform(get(path, id).header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.canManage").value(false))
				.andExpect(jsonPath("$.candidates.length()").value(0));
		mvc.perform(get(path, id).header("Authorization", "Bearer " + sessions.issue(900000003).accessToken()))
				.andExpect(status().isNotFound());
	}
}
