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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
	void listsRealHierarchyAndSearchesQualifiedNamesWithoutDownloadingGeometry() throws Exception {
		String auth = "Bearer " + sessions.issue(900000001).accessToken();
		String path = "/api/v1/regions";
		mvc.perform(get(path)).andExpect(status().isUnauthorized());
		mvc.perform(get(path).header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.regions.length()").value(16))
				.andExpect(jsonPath("$.regions[0].code").value("11"))
				.andExpect(jsonPath("$.regions[0].name").value("서울특별시"))
				.andExpect(jsonPath("$.regions[0].geometry").doesNotExist());
		mvc.perform(get(path).param("parentCode", "11").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.regions.length()").value(25))
				.andExpect(jsonPath("$.regions[0].parentCode").value("11"));
		mvc.perform(get(path).param("parentCode", "11440").param("q", "서교").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.regions.length()").value(1))
				.andExpect(jsonPath("$.regions[0].code").value("1144066000"))
				.andExpect(jsonPath("$.regions[0].fullName").value("서울특별시 마포구 서교동"))
				.andExpect(jsonPath("$.regions[0].level").value("EUPMYEONDONG"))
				.andExpect(jsonPath("$.regions[0].longitude").isNumber())
				.andExpect(jsonPath("$.regions[0].latitude").isNumber());
		mvc.perform(get(path).param("q", "마포구 서교동").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.regions[0].code").value("1144066000"));
		mvc.perform(get(path).param("parentCode", "missing").header("Authorization", auth)).andExpect(status().isNotFound());
		mvc.perform(get(path).param("q", "  ").header("Authorization", auth)).andExpect(status().isBadRequest());
	}

	@Test
	void returnsOneGeoJsonFeatureAndResolvesPositionsWithoutSavingThem() throws Exception {
		String auth = "Bearer " + sessions.issue(900000001).accessToken();
		String boundary = "/api/v1/regions/{code}/boundary";
		mvc.perform(get(boundary, "11")).andExpect(status().isUnauthorized());
		for (String code : List.of("11", "11440", "1144066000")) {
			mvc.perform(get(boundary, code).header("Authorization", auth)).andExpect(status().isOk())
					.andExpect(jsonPath("$.type").value("Feature")).andExpect(jsonPath("$.id").value(code))
					.andExpect(jsonPath("$.properties.version").value("2026-10-01"))
					.andExpect(jsonPath("$.geometry.coordinates").isNotEmpty());
		}
		mvc.perform(get(boundary, "test-g34-dong").header("Authorization", auth)).andExpect(status().isNotFound());
		String path = "/api/v1/regions/resolve";
		mvc.perform(post(path).header("Authorization", auth).contentType("application/json")
				.content("{\"longitude\":126.92379,\"latitude\":37.55491}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.code").value("1144066000"))
				.andExpect(jsonPath("$.parentCode").value("11440"));
		mvc.perform(post(path).header("Authorization", auth).contentType("application/json")
				.content("{\"longitude\":0,\"latitude\":0}")).andExpect(status().isNotFound());
		mvc.perform(post(path).header("Authorization", auth).contentType("application/json")
				.content("{\"longitude\":37,\"latitude\":126}")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/users/me/discover-filter").header("Authorization", auth))
				.andExpect(jsonPath("$.regionCodes.length()").value(0));
	}

	@Test
	void validatesSnapshotAndPreservesLegacyReferences() throws Exception {
		assertEquals(3831, jdbc.sql("SELECT count(*) FROM region_boundaries").query(Integer.class).single());
		assertEquals(9795, jdbc.sql("""
				SELECT count(*) FROM region_adjacencies a JOIN region_boundaries b ON b.code=a.region_code
				JOIN region_boundaries c ON c.code=a.adjacent_region_code
				""").query(Integer.class).single());
		assertEquals(0, jdbc.sql("""
				SELECT count(*) FROM regions r JOIN region_boundaries b ON b.code=r.code
				LEFT JOIN regions p ON p.code=r.parent_code
				WHERE NOT (b.bounds @> point(b.longitude,b.latitude)) OR
					(r.level='SIDO' AND r.parent_code IS NOT NULL) OR
					(r.level='SIGUNGU' AND p.level IS DISTINCT FROM 'SIDO') OR
					(r.level='EUPMYEONDONG' AND p.level IS DISTINCT FROM 'SIGUNGU')
				""").query(Integer.class).single());
		String auth = "Bearer " + sessions.issue(900000006).accessToken();
		long legacy = groupIn(900000001, "test-g34-dong");
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-dong", "11440").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].id").value(legacy));
		assertEquals("test-g34-dong", jdbc.sql("SELECT region_code FROM user_profiles WHERE user_id=900000001")
				.query(String.class).single());
		mvc.perform(get("/api/v1/regions").param("q", "테스트동").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.regions").isEmpty());
		mvc.perform(post("/api/v1/regions/resolve").contentType("application/json")
				.content("{\"latitude\":33.507349,\"longitude\":126.954912}").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.code").value("5011033000"));
	}

	@Test
	void appliesRealRegionsAndAdjacentDongsWithOtherFiltersAndResetsSelection() throws Exception {
		String auth = "Bearer " + sessions.issue(900000006).accessToken();
		String path = "/api/v1/users/me/discover-filter";
		long seogyo = groupIn(900000001, "1144066000");
		long hapjeong = groupIn(900000002, "1144068000");
		long udo = groupIn(900000003, "5011033000");
		assertTrue(adjacency.adjacentRegionCodes("1144066000").contains("1144068000"));
		assertEquals(List.of(), adjacency.adjacentRegionCodes("5011033000"));
		mvc.perform(get("/api/v1/groups").param("regionCode", "1144066000").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2))
				.andExpect(jsonPath("$.groups[0].id").value(seogyo)).andExpect(jsonPath("$.groups[1].id").value(hapjeong));
		mvc.perform(get("/api/v1/groups").param("regionCode", "5011033000").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].id").value(udo));
		mvc.perform(get("/api/v1/groups").param("regionCode", "1144066000", "5011033000").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2))
				.andExpect(jsonPath("$.groups[0].id").value(udo)).andExpect(jsonPath("$.groups[1].id").value(seogyo));
		mvc.perform(get("/api/v1/groups").param("regionCode", "11", "11440", "1144066000").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2));
		mvc.perform(get("/api/v1/groups").param("regionCode", "11440", "1144066000").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2))
				.andExpect(jsonPath("$.groups[0].id").value(hapjeong));
		mvc.perform(get("/api/v1/groups").param("regionCode", "11440").param("gender", "MALE")
				.param("minAge", "26").param("maxAge", "29").param("interestId", "31001").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups").isEmpty());
		mvc.perform(get("/api/v1/groups").param("regionCode", "11440").param("gender", "MALE")
				.param("minAge", "23").param("maxAge", "26").param("interestId", "31002").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups").isEmpty());
		mvc.perform(put(path).header("Authorization", auth).contentType("application/json").content("""
				{"gender":"MALE","minAge":23,"maxAge":26,"regionCodes":["11","11440","1144066000","5011033000"],"interestIds":[31001]}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.regionCodes.length()").value(2));
		mvc.perform(get(path).header("Authorization", auth)).andExpect(jsonPath("$.regionCodes[0]").value("11"))
				.andExpect(jsonPath("$.regionCodes[1]").value("5011033000")).andExpect(jsonPath("$.minAge").value(23));
		mvc.perform(get("/api/v1/groups").param("regionCode", "11440").param("gender", "MALE")
				.param("minAge", "23").param("maxAge", "26").param("interestId", "31001").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(seogyo));
		mvc.perform(put(path).header("Authorization", auth).contentType("application/json").content("""
				{"gender":"ALL","minAge":null,"maxAge":null,"regionCodes":[],"interestIds":[]}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.regionCodes").isEmpty());
		mvc.perform(get(path).header("Authorization", auth)).andExpect(jsonPath("$.regionCodes").isEmpty());
		mvc.perform(get("/api/v1/groups").header("Authorization", auth)).andExpect(jsonPath("$.groups.length()").value(3));
	}

	private long groupIn(long owner, String region) {
		long group = seedGroup(owner);
		jdbc.sql("UPDATE groups SET region_code=:code WHERE id=:id").param("code", region).param("id", group).update();
		jdbc.sql("""
				UPDATE users SET birth_year=extract(year from statement_timestamp() at time zone 'Asia/Seoul')::int-25
				WHERE id=:id
				""").param("id", owner).update();
		jdbc.sql("""
				INSERT INTO user_profiles(user_id,nickname,profile_image_key,gender,region_code,updated_at)
				VALUES (:id,:nickname,'profile/test.jpg',:gender,:code,statement_timestamp())
				""").param("id", owner).param("nickname", "member" + (owner - 900000000))
				.param("gender", owner == 900000002 ? "FEMALE" : "MALE").param("code", region).update();
		jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:id,31001)").param("id", group).update();
		return group;
	}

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
