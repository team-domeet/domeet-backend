package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.service.RegionAdjacencyProvider;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HomeIntegrationPostgresTests extends GroupTestSupport {

	@Autowired
	RegionAdjacencyProvider adjacency;

	@Test
	void listsGroupsWithoutMockAndResolvesBothDirectionsOfOneBoundary() throws Exception {
		String auth = "Bearer " + sessions.issue(900000001).accessToken();
		long groupId = seedGroup(900000002);
		mvc.perform(get("/api/v1/groups").header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.groups[0].id").value(groupId));
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-dong").header("Authorization", auth))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));
		assertEquals(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE,
				assertThrows(CustomException.class, () -> adjacency.adjacentRegionCodes("test-g34-dong")).getErrorCode());
		jdbc.sql("INSERT INTO regions(code,name,level,is_active) VALUES ('test-g34-zz','인접동','EUPMYEONDONG',true)").update();
		jdbc.sql("INSERT INTO region_adjacencies VALUES ('test-g34-dong','test-g34-zz')").update();
		assertEquals(List.of("test-g34-zz"), adjacency.adjacentRegionCodes("test-g34-dong"));
		assertEquals(List.of("test-g34-dong"), adjacency.adjacentRegionCodes("test-g34-zz"));
	}

	@Test
	void onlyActiveOperatorsCanHideAndRestoreAnActiveGroup() throws Exception {
		long group = seedGroup(900000001);
		String path = "/api/v1/admin/groups/{groupId}/discovery-visibility";
		String owner = "Bearer " + sessions.issue(900000001).accessToken();
		String operator = "Bearer " + sessions.issue(900000002).accessToken();
		jdbc.sql("INSERT INTO admin_accounts(user_id, role, is_active) VALUES (900000002,'ADMIN',false)").update();
		String hide = "{\"hidden\":true}";
		mvc.perform(put(path, group).contentType("application/json").content(hide)).andExpect(status().isUnauthorized());
		for (String auth : List.of(owner, operator)) {
			mvc.perform(put(path, group).header("Authorization", auth).contentType("application/json").content(hide))
					.andExpect(status().isForbidden());
		}
		jdbc.sql("UPDATE admin_accounts SET is_active=true WHERE user_id=900000002").update();
		mvc.perform(put(path, group).header("Authorization", operator).contentType("application/json").content("{}"))
				.andExpect(status().isBadRequest());
		for (int attempt = 0; attempt < 2; attempt++) {
			mvc.perform(put(path, group).header("Authorization", operator).contentType("application/json").content(hide))
					.andExpect(status().isNoContent());
		}
		mvc.perform(get("/api/v1/groups").header("Authorization", owner)).andExpect(status().isOk())
				.andExpect(jsonPath("$.groups.length()").value(0));
		String name = jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", group).query(String.class).single();
		mvc.perform(get("/api/v1/groups").header("Authorization", owner).param("name", name))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(0));
		mvc.perform(put(path, group).header("Authorization", operator).contentType("application/json").content("{\"hidden\":false}"))
				.andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/groups").header("Authorization", owner).param("name", name))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].id").value(group));
		assertEquals(List.of("HIDE_GROUP_FROM_DISCOVERY", "RESTORE_GROUP_TO_DISCOVERY"), jdbc.sql("""
				SELECT action FROM admin_audit_logs WHERE target_id=:id AND target_type='GROUP' ORDER BY id
				""").param("id", group).query(String.class).list());
		jdbc.sql("UPDATE groups SET status='DISBANDED',disbanded_at=now() WHERE id=:id").param("id", group).update();
		mvc.perform(put(path, group).header("Authorization", operator).contentType("application/json").content(hide))
				.andExpect(status().isNotFound());
	}

	@Test
	void checksOnlyOwnUnexpiredUnreadNotificationsAcrossPages() throws Exception {
		String path = "/api/v1/notifications/unread-status";
		mvc.perform(get(path)).andExpect(status().isUnauthorized());
		String auth = "Bearer " + sessions.issue(900000001).accessToken();
		jdbc.sql("""
				WITH events AS (
					INSERT INTO notification_events(event_key,type,created_at)
					SELECT 'home254-' || n,'MATCH_SUCCEEDED',now() FROM generate_series(1,34) n
					RETURNING id,event_key
				)
				INSERT INTO notifications(user_id,event_id,type,title,body,created_at,expires_at,read_at)
				SELECT CASE WHEN event_key='home254-1' THEN 900000002 ELSE 900000001 END,
					id,'MATCH_SUCCEEDED','알림','본문',now()-interval '2 days',
					CASE WHEN event_key='home254-2' THEN now()-interval '1 day' ELSE now()+interval '1 day' END,
					CASE WHEN event_key IN ('home254-1','home254-2','home254-3') THEN NULL ELSE now() END
				FROM events ORDER BY id
				""").update();
		mvc.perform(get(path).header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.hasUnread").value(true));
		jdbc.sql("UPDATE notifications SET read_at=now() WHERE event_id IN (SELECT id FROM notification_events WHERE event_key='home254-3')").update();
		mvc.perform(get(path).header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.hasUnread").value(false));
	}
}
