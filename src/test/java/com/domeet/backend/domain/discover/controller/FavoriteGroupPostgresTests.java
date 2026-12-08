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

	private String authorization() {
		return "Bearer " + sessions.issue(USER_ID).accessToken();
	}

	private String favoritePath(long groupId) {
		return "/api/v1/users/me/favorite-groups/" + groupId;
	}
}
