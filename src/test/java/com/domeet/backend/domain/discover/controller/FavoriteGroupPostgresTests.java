package com.domeet.backend.domain.discover.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class FavoriteGroupPostgresTests {
	private static final long USER_ID = 910000001;
	private static final String REGION_CODE = "test-d03-dong";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcClient jdbc;
	@Autowired
	private LoginSessionService sessions;

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@BeforeEach
	void fixtures() {
		clearGroups();
		jdbc.sql("DELETE FROM user_sessions WHERE user_id=:userId").param("userId", USER_ID).update();
		jdbc.sql("DELETE FROM users WHERE id=910000002").update();
		jdbc.sql("DELETE FROM users WHERE id IN (910000003,910000004,910000005)").update();
		jdbc.sql("DELETE FROM users WHERE id=:userId").param("userId", USER_ID).update();
		jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (:userId,'ACTIVE')")
				.param("userId", USER_ID).update();
		jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES (:code,'테스트동','EUPMYEONDONG',true) ON CONFLICT (code) DO UPDATE SET is_active=true")
				.param("code", REGION_CODE).update();
	}

	@AfterEach
	void cleanupFixtures() {
		clearGroups();
		jdbc.sql("DELETE FROM user_sessions WHERE user_id=:userId").param("userId", USER_ID).update();
		jdbc.sql("DELETE FROM users WHERE id=910000002").update();
		jdbc.sql("DELETE FROM users WHERE id IN (910000003,910000004,910000005)").update();
		jdbc.sql("DELETE FROM users WHERE id=:userId").param("userId", USER_ID).update();
	}

	@Test
	void registersAndRemovesFavoriteIdempotentlyForAuthenticatedUser() throws Exception {
		long groupId = seedGroup();
		String authorization = authorization();

		mvc.perform(put(favoritePath(groupId)).header("Authorization", authorization)).andExpect(status().isNoContent());
		mvc.perform(put(favoritePath(groupId)).header("Authorization", authorization)).andExpect(status().isNoContent());
		assertEquals(1, favoriteCount(groupId));

		mvc.perform(delete(favoritePath(groupId)).header("Authorization", authorization)).andExpect(status().isNoContent());
		mvc.perform(delete(favoritePath(groupId)).header("Authorization", authorization)).andExpect(status().isNoContent());
		assertEquals(0, favoriteCount(groupId));
	}

	@Test
	void rejectsMissingGroupAndInvalidSession() throws Exception {
		mvc.perform(put(favoritePath(Long.MAX_VALUE)).header("Authorization", authorization()))
				.andExpect(status().isNotFound());
		mvc.perform(put(favoritePath(seedGroup())))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void listsOwnFavoritesInStableTwentyItemCursorPages() throws Exception {
		List<Long> groupIds = seedGroups(21);
		for (long groupId : groupIds) {
			insertFavorite(USER_ID, groupId, "2026-12-10T00:00:00Z");
		}

		var first = mvc.perform(get(favoriteListPath()).header("Authorization", authorization()))
				.andExpect(status().isOk())
				.andReturn();
		var firstBody = tools.jackson.databind.json.JsonMapper.shared().readTree(first.getResponse().getContentAsString());
		assertEquals(20, firstBody.path("groups").size());
		assertEquals(groupIds.get(20), firstBody.path("groups").get(0).path("groupId").asLong());
		assertEquals(groupIds.get(1), firstBody.path("groups").get(19).path("groupId").asLong());
		assertTrue(firstBody.path("nextCursor").isTextual());
		assertEquals("2026-12-10T00:00:00Z", firstBody.path("groups").get(0).path("favoritedAt").asText());
		assertEquals("테스트동", firstBody.path("groups").get(0).path("region").path("name").asText());
		assertEquals("no-store", first.getResponse().getHeader("Cache-Control"));

		var second = mvc.perform(get(favoriteListPath()).param("cursor", firstBody.path("nextCursor").asText())
				.header("Authorization", authorization()))
				.andExpect(status().isOk()).andReturn();
		var secondBody = tools.jackson.databind.json.JsonMapper.shared().readTree(second.getResponse().getContentAsString());
		assertEquals(1, secondBody.path("groups").size());
		assertEquals(groupIds.getFirst(), secondBody.path("groups").get(0).path("groupId").asLong());
		assertTrue(secondBody.path("nextCursor").isNull());
	}

	@Test
	void listsOnlyTheAuthenticatedUsersActiveFavoriteGroups() throws Exception {
		long activeGroup = seedGroup();
		long disbandedGroup = seedGroup();
		long otherUserGroup = seedGroup();
		jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (910000002,'ACTIVE')").update();
		jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (910000003,'ACTIVE'),(910000004,'WITHDRAWN'),(910000005,'ACTIVE')").update();
		insertFavorite(USER_ID, activeGroup, "2026-12-10T00:00:00Z");
		insertFavorite(USER_ID, disbandedGroup, "2026-12-10T00:00:01Z");
		insertFavorite(910000002, otherUserGroup, "2026-12-10T00:00:02Z");
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:groupId")
				.param("groupId", disbandedGroup).update();
		jdbc.sql("INSERT INTO group_members (group_id,user_id,joined_at) VALUES (:groupId,910000003,statement_timestamp()),(:groupId,910000004,statement_timestamp())")
				.param("groupId", activeGroup).update();
		jdbc.sql("INSERT INTO group_members (group_id,user_id,joined_at,left_at,leave_reason) VALUES (:groupId,910000005,statement_timestamp()-interval '1 second',statement_timestamp(),'LEFT')")
				.param("groupId", activeGroup).update();

		var response = mvc.perform(get(favoriteListPath()).header("Authorization", authorization()))
				.andExpect(status().isOk()).andReturn();
		var body = tools.jackson.databind.json.JsonMapper.shared().readTree(response.getResponse().getContentAsString());
		assertEquals(1, body.path("groups").size());
		assertEquals(activeGroup, body.path("groups").get(0).path("groupId").asLong());
		assertEquals(1, body.path("groups").get(0).path("memberCount").asInt());
		assertTrue(body.path("nextCursor").isNull());
	}

	@Test
	void returnsAnEmptyPageAndRejectsMalformedFavoriteCursor() throws Exception {
		var empty = mvc.perform(get(favoriteListPath()).header("Authorization", authorization()))
				.andExpect(status().isOk()).andReturn();
		var body = tools.jackson.databind.json.JsonMapper.shared().readTree(empty.getResponse().getContentAsString());
		assertTrue(body.path("groups").isEmpty());
		assertTrue(body.path("nextCursor").isNull());
		mvc.perform(get(favoriteListPath()).param("cursor", "%%%not-a-cursor%%%").header("Authorization", authorization()))
				.andExpect(status().isBadRequest());
		mvc.perform(get(favoriteListPath())).andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsFavoriteBeyondOneHundredWithoutRemovingExistingRows() throws Exception {
		List<Long> groupIds = seedGroups(101);
		for (long groupId : groupIds.subList(0, 100)) {
			jdbc.sql("INSERT INTO favorite_groups (user_id,group_id) VALUES (:userId,:groupId)")
					.param("userId", USER_ID).param("groupId", groupId).update();
		}

		mvc.perform(put(favoritePath(groupIds.get(100))).header("Authorization", authorization()))
				.andExpect(status().isConflict());
		assertEquals(100, jdbc.sql("SELECT count(*) FROM favorite_groups WHERE user_id=:userId")
				.param("userId", USER_ID).query(Integer.class).single());
	}

	@Test
	void serializesConcurrentRegistrationsAtTheOneHundredGroupLimit() throws Exception {
		List<Long> groupIds = seedGroups(101);
		for (long groupId : groupIds.subList(0, 99)) {
			jdbc.sql("INSERT INTO favorite_groups (user_id,group_id) VALUES (:userId,:groupId)")
					.param("userId", USER_ID).param("groupId", groupId).update();
		}
		String authorization = authorization();
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> registerWhenReleased(start, authorization, groupIds.get(99)));
			var second = executor.submit(() -> registerWhenReleased(start, authorization, groupIds.get(100)));
			start.countDown();
			List<Integer> statuses = List.of(first.get().getResponse().getStatus(), second.get().getResponse().getStatus());
			assertTrue(statuses.contains(204));
			assertTrue(statuses.contains(409));
		}
		assertEquals(100, jdbc.sql("SELECT count(*) FROM favorite_groups WHERE user_id=:userId")
				.param("userId", USER_ID).query(Integer.class).single());
	}

	private MvcResult registerWhenReleased(CountDownLatch start, String authorization, long groupId) throws Exception {
		start.await();
		return mvc.perform(put(favoritePath(groupId)).header("Authorization", authorization)).andReturn();
	}

	private List<Long> seedGroups(int count) {
		var groupIds = new ArrayList<Long>();
		for (int i = 0; i < count; i++) {
			groupIds.add(seedGroup());
		}
		return groupIds;
	}

	private void clearGroups() {
		jdbc.sql("DELETE FROM favorite_groups WHERE user_id=:userId OR group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-d03%')")
				.param("userId", USER_ID).update();
		jdbc.sql("DELETE FROM group_interests WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-d03%')").update();
		jdbc.sql("DELETE FROM group_members WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-d03%')").update();
		jdbc.sql("DELETE FROM groups WHERE region_code LIKE 'test-d03%'").update();
	}

	private long seedGroup() {
		return jdbc.sql("""
				INSERT INTO groups (name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
				VALUES ('관심 그룹',:regionCode,:userId,'ACTIVE',:requestId,:requestHash) RETURNING id
				""")
				.param("regionCode", REGION_CODE).param("userId", USER_ID).param("requestId", UUID.randomUUID())
				.param("requestHash", "a".repeat(64)).query(Long.class).single();
	}

	private int favoriteCount(long groupId) {
		return jdbc.sql("SELECT count(*) FROM favorite_groups WHERE user_id=:userId AND group_id=:groupId")
				.param("userId", USER_ID).param("groupId", groupId).query(Integer.class).single();
	}

	private void insertFavorite(long userId, long groupId, String createdAt) {
		jdbc.sql("INSERT INTO favorite_groups (user_id,group_id,created_at) VALUES (:userId,:groupId,CAST(:createdAt AS timestamptz))")
				.param("userId", userId).param("groupId", groupId).param("createdAt", createdAt).update();
	}

	private String authorization() {
		return "Bearer " + sessions.issue(USER_ID).accessToken();
	}

	private String favoritePath(long groupId) {
		return "/api/v1/users/me/favorite-groups/" + groupId;
	}

	private String favoriteListPath() {
		return "/api/v1/users/me/favorite-groups";
	}
}
