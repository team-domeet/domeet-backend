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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HomeIntegrationPostgresTests extends GroupTestSupport {

	@Autowired
	RegionAdjacencyProvider adjacency;

	@Test
	void requiresVisibilityIntegrationAndResolvesBothDirectionsOfOneBoundary() throws Exception {
		String auth = "Bearer " + sessions.issue(900000001).accessToken();
		mvc.perform(get("/api/v1/groups").header("Authorization", auth)).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));
		assertEquals(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE,
				assertThrows(CustomException.class, () -> adjacency.adjacentRegionCodes("test-g34-dong")).getErrorCode());
		jdbc.sql("INSERT INTO regions(code,name,level,is_active) VALUES ('test-g34-zz','인접동','EUPMYEONDONG',true)").update();
		jdbc.sql("INSERT INTO region_adjacencies VALUES ('test-g34-dong','test-g34-zz')").update();
		assertEquals(List.of("test-g34-zz"), adjacency.adjacentRegionCodes("test-g34-dong"));
		assertEquals(List.of("test-g34-dong"), adjacency.adjacentRegionCodes("test-g34-zz"));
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
