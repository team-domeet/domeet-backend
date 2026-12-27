package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.repository.GroupDiscoveryRepository;
import com.domeet.backend.domain.group.service.RecentGroupViewRetentionService;
import com.domeet.backend.domain.group.service.RegionAdjacencyProvider;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"domeet.group.mock.allowed-user-ids=900000001,900000002",
		"domeet.group.mock.adjacency-fixtures=test-g34-dong=test-g34-neighbor"})
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupDiscoveryPostgresTests extends GroupTestSupport {

	@Autowired
	RegionAdjacencyProvider adjacency;
	@Autowired
	RecentGroupViewRetentionService recentViews;
	@Autowired
	GroupDiscoveryRepository discovery;
	@Autowired
	TransactionTemplate transactions;

	@BeforeEach
	void adjacencyFixtureRegions() {
		jdbc.sql("INSERT INTO regions(code,name,level,is_active) VALUES ('test-g34-neighbor','인접동','EUPMYEONDONG',true) ON CONFLICT(code) DO UPDATE SET is_active=true").update();
	}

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
	void searchesActiveInterestNamesOncePerGroupAndKeepsExplicitFilters() throws Exception {
		long exact = seedGroup(900000001);
		long partial = seedGroup(900000002);
		long byInterest = seedGroup(900000003);
		long inactive = seedGroup(900000004);
		long hidden = seedGroup(900000005);
		jdbc.sql("UPDATE groups SET name='Camp' WHERE id=:id").param("id", exact).update();
		jdbc.sql("UPDATE groups SET name='Summer CAMP' WHERE id=:id").param("id", partial).update();
		jdbc.sql("UPDATE groups SET discovery_hidden=true WHERE id=:id").param("id", hidden).update();
		jdbc.sql("UPDATE interests SET name='Camping' WHERE id=31001").update();
		jdbc.sql("UPDATE interests SET name='Camp fire' WHERE id=31002").update();
		jdbc.sql("UPDATE interests SET name='Camp disabled', is_active=false WHERE id=31006").update();
		jdbc.sql("""
				INSERT INTO group_interests(group_id,interest_id) VALUES
				(:partial,31001),(:card,31001),(:card,31002),(:inactive,31006),(:hidden,31001)
				""").param("partial", partial).param("card", byInterest).param("inactive", inactive).param("hidden", hidden).update();
		String auth = "Bearer " + sessions.issue(900000006).accessToken();
		mvc.perform(get("/api/v1/groups").param("name", " cAMP ").param("regionCode", "test-g34-neighbor")
				.header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.groups.length()").value(3))
				.andExpect(jsonPath("$.groups[0].id").value(exact))
				.andExpect(jsonPath("$.groups[1].id").value(partial))
				.andExpect(jsonPath("$.groups[2].id").value(byInterest))
				.andExpect(jsonPath("$.groups[2].interests.length()").value(2));
		mvc.perform(get("/api/v1/groups").param("name", "camp").param("interestId", "31002")
				.header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(byInterest));
		mvc.perform(get("/api/v1/groups").param("name", "%").header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(0));
	}

	@Test
	void continuesFromNameMatchesIntoInterestOnlyPagesWithoutRepeatingGroups() throws Exception {
		long exact = seedGroup(900000001);
		long partial = seedGroup(900000002);
		jdbc.sql("UPDATE groups SET name='캠핑' WHERE id=:id").param("id", exact).update();
		jdbc.sql("UPDATE groups SET name='주말 캠핑' WHERE id=:id").param("id", partial).update();
		jdbc.sql("UPDATE interests SET name='캠핑 여행' WHERE id=31006").update();
		var ids = new java.util.ArrayList<Long>();
		for (int i = 0; i < 40; i++) {
			long group = seedGroup(900000001 + i % 2);
			ids.add(group);
			jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:id,31006)").param("id", group).update();
		}
		jdbc.sql("UPDATE groups SET created_at='2026-01-03T00:00:00Z' WHERE id IN (:ids)").param("ids", ids).update();
		var expected = new java.util.ArrayList<>(List.of(exact, partial));
		expected.addAll(ids.reversed());
		String auth = "Bearer " + sessions.issue(900000003).accessToken();
		String cursor = null;
		for (int start = 0; start < expected.size(); start += 20) {
			var request = get("/api/v1/groups").param("name", "캠핑").header("Authorization", auth);
			if (cursor != null) {
				request.param("cursor", cursor);
			}
			var result = mvc.perform(request).andExpect(status().isOk()).andReturn();
			var page = tools.jackson.databind.json.JsonMapper.shared().readTree(result.getResponse().getContentAsByteArray());
			var actual = new java.util.ArrayList<Long>();
			page.path("groups").forEach(card -> actual.add(card.path("id").asLong()));
			assertEquals(expected.subList(start, Math.min(start + 20, expected.size())), actual);
			cursor = page.path("nextCursor").asString(null);
			assertEquals(start + 20 < expected.size(), cursor != null);
		}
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
	void deduplicatesRepeatedRegionCodes() throws Exception {
		String authorization = "Bearer " + sessions.issue(900000001).accessToken();
		var request = get("/api/v1/groups").header("Authorization", authorization);
		for (int index = 0; index < 21; index++) {
			request.param("regionCode", "test-g34-dong");
		}
		mvc.perform(request).andExpect(status().isOk());
	}

	@Test
	void restoresAppliedFilterAndNormalizesAncestorSelectionPerAccount() throws Exception {
		jdbc.sql("INSERT INTO regions(code,name,level,is_active) VALUES ('test-g34-parent','상위','SIGUNGU',true) ON CONFLICT(code) DO NOTHING").update();
		jdbc.sql("UPDATE regions SET parent_code='test-g34-parent' WHERE code='test-g34-dong'").update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		String other = "Bearer " + sessions.issue(900000004).accessToken();
		String path = "/api/v1/users/me/discover-filter";
		mvc.perform(put(path).header("Authorization", authorization).contentType("application/json").content("""
				{"gender":"MIXED","minAge":20,"maxAge":60,"regionCodes":["test-g34-parent","test-g34-dong"],"interestIds":[31001]}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.regionCodes.length()").value(1))
				.andExpect(jsonPath("$.regionCodes[0]").value("test-g34-parent"));
		mvc.perform(get(path).header("Authorization", authorization)).andExpect(status().isOk())
				.andExpect(jsonPath("$.gender").value("MIXED")).andExpect(jsonPath("$.maxAge").value(60));
		mvc.perform(get(path).header("Authorization", other)).andExpect(status().isOk())
				.andExpect(jsonPath("$.gender").value("ALL")).andExpect(jsonPath("$.regionCodes.length()").value(0));
		mvc.perform(get("/api/v1/users/me/discover-filter-options").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.regions[?(@.code == 'test-g34-dong')].parentCode").value("test-g34-parent"));
		mvc.perform(put(path).header("Authorization", authorization).contentType("application/json").content("""
				{"gender":"ALL","minAge":30,"maxAge":20,"regionCodes":[],"interestIds":[]}
				""")).andExpect(status().isBadRequest());
		mvc.perform(get(path).header("Authorization", authorization)).andExpect(jsonPath("$.gender").value("MIXED"));
	}

	@Test
	void showsOnlyThreeCurrentProfilePhotosAndSearchesNationwide() throws Exception {
		long group = seedGroup(900000001);
		jdbc.sql("UPDATE groups SET name='Home Preview',description='카드 소개' WHERE id=:id").param("id", group).update();
		for (long id = 900000001; id <= 900000006; id++) {
			if (id != 900000001) {
				addMember(group, id);
			}
			seedProfile(id, "member" + (id - 900000000), "MALE");
			jdbc.sql("UPDATE user_profiles SET profile_image_key=:key WHERE user_id=:id")
					.param("key", "profile/" + id + ".jpg").param("id", id).update();
		}
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:id AND user_id=900000002")
				.param("id", group).update();
		String auth = "Bearer " + sessions.issue(900000007).accessToken();
		mvc.perform(get("/api/v1/groups").param("name", "HOME preview").param("regionCode", "test-g34-neighbor")
				.header("Authorization", auth)).andExpect(status().isOk())
				.andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].description").value("카드 소개"))
				.andExpect(jsonPath("$.groups[0].memberCount").value(5))
				.andExpect(jsonPath("$.groups[0].memberProfileImageKeys.length()").value(3))
				.andExpect(jsonPath("$.groups[0].memberProfileImageKeys[0]").value("profile/900000001.jpg"))
				.andExpect(jsonPath("$.groups[0].memberProfileImageKeys[1]").value("profile/900000003.jpg"))
				.andExpect(jsonPath("$.groups[0].memberProfileImageKeys[2]").value("profile/900000004.jpg"))
				.andExpect(jsonPath("$.groups[0].averageAge").doesNotExist());
	}

	@Test
	void filtersAverageAgeWithoutRoundingAndExcludesUnknownAges() throws Exception {
		long group = seedGroup(900000001);
		long unknown = seedGroup(900000002);
		jdbc.sql("UPDATE groups SET name='Age filter test' WHERE id IN (:ids)").param("ids", List.of(group, unknown)).update();
		jdbc.sql("""
				UPDATE users SET birth_year = EXTRACT(YEAR FROM statement_timestamp() AT TIME ZONE 'Asia/Seoul')::integer - 24
				WHERE id=900000001
				""").update();
		jdbc.sql("""
				UPDATE users SET birth_year = EXTRACT(YEAR FROM statement_timestamp() AT TIME ZONE 'Asia/Seoul')::integer - 25
				WHERE id=900000004
				""").update();
		jdbc.sql("INSERT INTO group_members(group_id,user_id,joined_at) VALUES (:group,900000004,now())").param("group", group).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		mvc.perform(get("/api/v1/groups").param("name", "Age filter test").param("minAge", "24").param("maxAge", "24")
				.header("Authorization", authorization)).andExpect(status().isOk())
				.andExpect(jsonPath("$.groups.length()").value(0));
		mvc.perform(get("/api/v1/groups").param("name", "Age filter test").param("minAge", "24").param("maxAge", "25")
				.header("Authorization", authorization)).andExpect(status().isOk())
				.andExpect(jsonPath("$.groups.length()").value(1)).andExpect(jsonPath("$.groups[0].id").value(group))
				.andExpect(jsonPath("$.groups[0].averageAge").value(24));
		mvc.perform(get("/api/v1/groups").param("name", "Age filter test").param("minAge", "19").param("maxAge", "60")
				.header("Authorization", authorization)).andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2));
	}

	@Test
	void excludesDisbandedGroupsAndKeepsGroupsWithInactiveRegions() throws Exception {
		long visible = seedGroup(900000001);
		long disbanded = seedGroup(900000002);
		jdbc.sql("UPDATE regions SET is_active=false WHERE code='test-g34-dong'").update();
		jdbc.sql("UPDATE groups SET status='DISBANDED',disbanded_at=statement_timestamp() WHERE id=:id").param("id", disbanded).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:visible,31006),(:disbanded,31006)")
				.param("visible", visible).param("disbanded", disbanded).update();
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(visible));
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").header("Authorization", authorization))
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
	}

	@Test
	void removesExpiredRecentViewsWithoutNewDetailRequests() {
		long groupId = seedGroup(900000001);
		jdbc.sql("""
				INSERT INTO recent_group_views(user_id,group_id,viewed_at) VALUES
				  (900000003,:id,statement_timestamp()-interval '720 hours'),
				  (900000004,:id,statement_timestamp()-interval '719 hours')
				""").param("id", groupId).update();
		recentViews.deleteExpiredViews();
		assertEquals(List.of(900000004L), jdbc.sql("SELECT user_id FROM recent_group_views WHERE group_id=:id")
				.param("id", groupId).query(Long.class).list());
	}

	@Test
	void listsAndDeletesOnlyMyUnexpiredRecentGroupRecords() throws Exception {
		long first = seedGroup(900000001);
		long newest = seedGroup(900000001);
		long expired = seedGroup(900000001);
		long disbanded = seedGroup(900000001);
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=now() WHERE id=:id")
				.param("id", disbanded).update();
		jdbc.sql("""
				INSERT INTO recent_group_views(user_id,group_id,viewed_at) VALUES
				  (900000003,:first,now()-interval '1 day'),
				  (900000003,:newest,now()),
				  (900000003,:expired,now()-interval '720 hours'),
				  (900000003,:disbanded,now()),
				  (900000004,:newest,now())
				""").param("first", first).param("newest", newest).param("expired", expired)
				.param("disbanded", disbanded).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		String path = "/api/v1/users/me/recent-groups";
		mvc.perform(get(path)).andExpect(status().isUnauthorized());
		mvc.perform(get(path).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.groups.length()").value(2))
				.andExpect(jsonPath("$.groups[0].groupId").value(newest))
				.andExpect(jsonPath("$.groups[0].viewedAt").isString())
				.andExpect(jsonPath("$.groups[0].memberCount").value(1))
				.andExpect(jsonPath("$.groups[1].groupId").value(first));
		mvc.perform(delete(path + "/{id}", newest).header("Authorization", authorization)).andExpect(status().isNoContent());
		mvc.perform(delete(path + "/{id}", newest).header("Authorization", authorization)).andExpect(status().isNoContent());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE user_id=900000004 AND group_id=:id")
				.param("id", newest).query(Integer.class).single());
		mvc.perform(get(path).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].groupId").value(first));
	}

	@Test
	void skipsRecentViewsLockedByAnotherTransaction() {
		long groupId = seedGroup(900000001);
		jdbc.sql("""
				INSERT INTO recent_group_views(user_id,group_id,viewed_at) VALUES
				  (900000003,:id,statement_timestamp())
				""").param("id", groupId).update();
		try (var executor = Executors.newSingleThreadExecutor()) {
			Instant cutoff = transactions.execute(status -> {
				Instant viewedAt = jdbc.sql("SELECT viewed_at FROM recent_group_views WHERE group_id=:id FOR UPDATE")
						.param("id", groupId).query(Instant.class).single();
				var cleanup = executor.submit(() -> discovery.deleteExpiredViews(viewedAt, 500));
				assertDoesNotThrow(() -> cleanup.get(10, TimeUnit.SECONDS));
				assertEquals(1, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE group_id=:id")
						.param("id", groupId).query(Integer.class).single());
				return viewedAt;
			});
			discovery.deleteExpiredViews(cutoff, 500);
			assertEquals(0, jdbc.sql("SELECT count(*) FROM recent_group_views WHERE group_id=:id")
					.param("id", groupId).query(Integer.class).single());
		}
	}

	@Test
	void returnsAtMostTwentyGroupsAndProvidesNextCursor() throws Exception {
		var groupIds = new java.util.ArrayList<Long>();
		for (int i = 0; i < 22; i++) {
			groupIds.add(seedGroup(900000001 + (i % 2)));
		}
		jdbc.sql("UPDATE groups SET created_at='2026-01-03T00:00:00Z' WHERE id IN (:ids)").param("ids", groupIds).update();
		for (long groupId : groupIds) {
			jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:id,31006)").param("id", groupId).update();
		}
		jdbc.sql("UPDATE groups SET discovery_hidden=true WHERE id=:id").param("id", groupIds.get(1)).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		var page = mvc.perform(get("/api/v1/groups").param("interestIds", "31006").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(20))
				.andExpect(jsonPath("$.groups[0].id").value(groupIds.getLast()))
				.andExpect(jsonPath("$.nextCursor").isNotEmpty()).andReturn();
		String cursor = tools.jackson.databind.json.JsonMapper.shared().readTree(page.getResponse().getContentAsString())
				.path("nextCursor").asText();
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").param("cursor", cursor).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(groupIds.getFirst()))
				.andExpect(jsonPath("$.nextCursor").doesNotExist());
		String legacyCursor = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
				("2026-01-03T00:00:00Z|" + groupIds.get(1)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").param("cursor", legacyCursor).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(groupIds.getFirst()));
	}

	@Test
	void expandsParentRegionAndDeduplicatesSelectedParentAndChild() throws Exception {
		long groupId = seedGroup(900000001);
		seedRegionHierarchy();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-sido")
				.header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(groupId));
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-sido", "test-g34-dong")
				.header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(groupId));
	}

	@Test
	void singleDongKeepsSelectedGroupsBeforeNewerAdjacentGroupsAcrossCursor() throws Exception {
		seedRegionHierarchy();
		var selectedGroups = new java.util.ArrayList<Long>();
		for (int i = 0; i < 21; i++) {
			selectedGroups.add(seedGroup(900000001));
		}
		long adjacent = seedGroupAtRegion(900000002, "test-g34-neighbor");
		jdbc.sql("UPDATE groups SET created_at='2026-01-01T00:00:00Z' WHERE id IN (:ids)").param("ids", selectedGroups).update();
		jdbc.sql("UPDATE groups SET created_at='2026-01-02T00:00:00Z' WHERE id=:id").param("id", adjacent).update();
		jdbc.sql("INSERT INTO regions(code,name,parent_code,level,is_active) VALUES ('test-g34-neighbor','인접동','test-g34-sigungu','EUPMYEONDONG',true) ON CONFLICT(code) DO UPDATE SET parent_code=excluded.parent_code,is_active=true")
				.update();
		assertEquals(1, jdbc.sql("SELECT count(*) FROM groups WHERE id=:id AND region_code='test-g34-neighbor' AND status='ACTIVE'")
				.param("id", adjacent).query(Integer.class).single());
		assertEquals(List.of("test-g34-neighbor"), adjacency.adjacentRegionCodes("test-g34-dong"));
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		var firstPage = mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-dong")
				.header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(20))
				.andExpect(jsonPath("$.groups[0].id").value(selectedGroups.getLast()))
				.andExpect(jsonPath("$.nextCursor").isNotEmpty()).andReturn();
		String cursor = tools.jackson.databind.json.JsonMapper.shared().readTree(firstPage.getResponse().getContentAsString())
				.path("nextCursor").asText();
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-dong").param("cursor", cursor)
				.header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2))
				.andExpect(jsonPath("$.groups[0].id").value(selectedGroups.getFirst()))
				.andExpect(jsonPath("$.groups[1].id").value(adjacent));
	}

	@Test
	void multipleSelectedRegionsDoNotAddUnselectedAdjacentRegions() throws Exception {
		seedRegionHierarchy();
		long selected = seedGroup(900000001);
		long additional = seedGroupAtRegion(900000002, "test-g34-other-dong");
		long unselectedAdjacent = seedGroupAtRegion(900000003, "test-g34-neighbor");
		String authorization = "Bearer " + sessions.issue(900000004).accessToken();
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-dong", "test-g34-other-dong")
				.header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2))
				.andExpect(jsonPath("$.groups[*].id").value(org.hamcrest.Matchers.containsInAnyOrder(
						Math.toIntExact(selected), Math.toIntExact(additional))))
				.andExpect(jsonPath("$.groups[*].id").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.hasItem(Math.toIntExact(unselectedAdjacent)))));
	}

	@Test
	void filtersByActualGroupGenderAndKeepsUnknownGenderGroupsOnlyInAllResults() throws Exception {
		long male = seedGroup(900000001);
		long female = seedGroup(900000002);
		long mixed = seedGroup(900000003);
		long unknown = seedGroup(900000005);
		jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:male,31006),(:female,31006),(:mixed,31006),(:unknown,31006)")
				.param("male", male).param("female", female).param("mixed", mixed).param("unknown", unknown).update();
		seedProfile(900000001, "male", "MALE");
		seedProfile(900000002, "female", "FEMALE");
		seedProfile(900000003, "mixed male", "MALE");
		seedProfile(900000004, "mixed female", "FEMALE");
		addMember(mixed, 900000004);
		String authorization = "Bearer " + sessions.issue(900000006).accessToken();
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").param("gender", "MALE").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(male))
				.andExpect(jsonPath("$.groups[0].gender").doesNotExist());
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").param("gender", "FEMALE").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(female));
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").param("gender", "MIXED").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(mixed));
		mvc.perform(get("/api/v1/groups").param("interestIds", "31006").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(4));
	}

	@Test
	void filtersByAnySelectedInterestAndRejectsInvalidGender() throws Exception {
		long first = seedGroup(900000001);
		long second = seedGroup(900000002);
		seedGroup(900000003);
		jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:groupId,31001)").param("groupId", first).update();
		jdbc.sql("INSERT INTO group_interests(group_id,interest_id) VALUES (:groupId,31002)").param("groupId", second).update();
		String authorization = "Bearer " + sessions.issue(900000004).accessToken();
		seedProfile(900000001, "male", "MALE");
		seedProfile(900000002, "female", "FEMALE");
		mvc.perform(get("/api/v1/groups").param("interestId", "31001", "31002").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(2));
		mvc.perform(get("/api/v1/groups").param("interestId", "31001", "31002").param("gender", "MALE")
				.header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1))
				.andExpect(jsonPath("$.groups[0].id").value(first));
		mvc.perform(get("/api/v1/groups").param("gender", "UNKNOWN").header("Authorization", authorization))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mvc.perform(get("/api/v1/groups").param("interestId", "32000").header("Authorization", authorization))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void failsClosedWhenSingleDongHasNoAdjacencyFixture() throws Exception {
		jdbc.sql("INSERT INTO regions(code,name,level,is_active) VALUES ('test-g34-other-dong','다른동','EUPMYEONDONG',true) ON CONFLICT(code) DO UPDATE SET is_active=true").update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		mvc.perform(get("/api/v1/groups").param("regionCode", "test-g34-other-dong").header("Authorization", authorization))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));
	}

	private long seedGroupAtRegion(long leaderId, String regionCode) {
		jdbc.sql("INSERT INTO regions(code,name,parent_code,level,is_active) VALUES ('test-g34-sigungu','테스트구','test-g34-sido','SIGUNGU',true) ON CONFLICT(code) DO UPDATE SET is_active=true").update();
		jdbc.sql("INSERT INTO regions(code,name,parent_code,level,is_active) VALUES (:code,'인접동','test-g34-sigungu','EUPMYEONDONG',true) ON CONFLICT(code) DO UPDATE SET is_active=true")
				.param("code", regionCode).update();
		long groupId = jdbc.sql("INSERT INTO groups(name,region_code,leader_user_id,status,creation_request_id,creation_request_hash) VALUES ('인접 그룹',:code,:leader,'ACTIVE',:key,:hash) RETURNING id")
				.param("code", regionCode).param("leader", leaderId).param("key", java.util.UUID.randomUUID())
				.param("hash", "a".repeat(64)).query(Long.class).single();
		addMember(groupId, leaderId);
		return groupId;
	}

	private void seedRegionHierarchy() {
		jdbc.sql("INSERT INTO regions(code,name,level,is_active) VALUES ('test-g34-sido','테스트시','SIDO',true) ON CONFLICT(code) DO UPDATE SET is_active=true").update();
		jdbc.sql("INSERT INTO regions(code,name,parent_code,level,is_active) VALUES ('test-g34-sigungu','테스트구','test-g34-sido','SIGUNGU',true) ON CONFLICT(code) DO UPDATE SET parent_code=excluded.parent_code,is_active=true").update();
		jdbc.sql("UPDATE regions SET parent_code='test-g34-sigungu', is_active=true WHERE code='test-g34-dong'").update();
	}

	private void seedProfile(long userId, String nickname, String gender) {
		jdbc.sql("INSERT INTO user_profiles(user_id,nickname,profile_image_key,gender,region_code,updated_at) VALUES (:id,:nickname,'profile/test.jpg',:gender,'test-g34-dong',statement_timestamp()) ON CONFLICT(user_id) DO UPDATE SET gender=excluded.gender")
				.param("id", userId).param("nickname", nickname).param("gender", gender).update();
	}
}
