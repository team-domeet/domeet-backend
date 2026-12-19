package com.domeet.backend.domain.group.controller;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.sql.Connection;
import java.sql.PreparedStatement;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class MyGroupContextPostgresTests extends GroupTestSupport {

	@Autowired
	private DataSource dataSource;

	@Test
	void listsActiveGroupsAndSelectsTheMostRecentlyJoinedGroupByDefault() throws Exception {
		long firstGroup = seedGroup(900000001);
		long secondGroup = seedGroup(900000002);
		long disbandedGroup = seedGroup(900000004);
		addMember(firstGroup, 900000003);
		addMember(secondGroup, 900000003);
		addMember(disbandedGroup, 900000003);
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:group")
				.param("group", disbandedGroup).update();
		jdbc.sql("UPDATE group_members SET joined_at=CASE group_id WHEN :first THEN statement_timestamp()-interval '2 minutes' ELSE statement_timestamp()-interval '1 minute' END WHERE user_id=:user")
				.param("first", firstGroup).param("user", 900000003).update();

		mvc.perform(get("/api/v1/users/me/groups")
				.header("Authorization", "Bearer " + sessions.issue(900000003).accessToken()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.selectedGroupId").value(secondGroup))
			.andExpect(jsonPath("$.groups.length()").value(2))
			.andExpect(jsonPath("$.groups[0].groupId").value(secondGroup))
			.andExpect(jsonPath("$.groups[0].isSelected").value(true))
			.andExpect(jsonPath("$.groups[0].memberCount").value(2))
			.andExpect(jsonPath("$.groups[0].userId").doesNotExist())
			.andExpect(jsonPath("$.groups[1].groupId").value(firstGroup))
			.andExpect(jsonPath("$.groups[1].isSelected").value(false))
			.andExpect(jsonPath("$.groups[?(@.groupId == " + disbandedGroup + ")]").isEmpty());
	}

	@Test
	void persistsAnExplicitSelectionAcrossSessions() throws Exception {
		long firstGroup = seedGroup(900000001);
		long secondGroup = seedGroup(900000002);
		addMember(firstGroup, 900000003);
		addMember(secondGroup, 900000003);
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();

		mvc.perform(put("/api/v1/users/me/groups/selected").header("Authorization", authorization)
				.contentType(MediaType.APPLICATION_JSON).content("{\"groupId\":" + firstGroup + "}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.selectedGroupId").value(firstGroup));

		mvc.perform(get("/api/v1/users/me/groups").header("Authorization", "Bearer " + sessions.issue(900000003).accessToken()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.selectedGroupId").value(firstGroup))
			.andExpect(jsonPath("$.groups[0].isSelected").value(false))
			.andExpect(jsonPath("$.groups[1].isSelected").value(true));
	}

	@Test
	void rejectsSelectingAnotherMembersGroupWithoutExposingMembership() throws Exception {
		long groupId = seedGroup(900000001);

		mvc.perform(put("/api/v1/users/me/groups/selected")
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken())
				.contentType(MediaType.APPLICATION_JSON).content("{\"groupId\":" + groupId + "}"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
	}

	@Test
	void rejectsSelectingLeftOrDisbandedGroups() throws Exception {
		long leftGroup = seedGroup(900000001);
		long disbandedGroup = seedGroup(900000002);
		addMember(leftGroup, 900000003);
		addMember(disbandedGroup, 900000003);
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:group AND user_id=900000003")
				.param("group", leftGroup).update();
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:group")
				.param("group", disbandedGroup).update();
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();

		mvc.perform(put("/api/v1/users/me/groups/selected").header("Authorization", authorization)
				.contentType(MediaType.APPLICATION_JSON).content("{\"groupId\":" + leftGroup + "}"))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
		mvc.perform(put("/api/v1/users/me/groups/selected").header("Authorization", authorization)
				.contentType(MediaType.APPLICATION_JSON).content("{\"groupId\":" + disbandedGroup + "}"))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
	}

	@Test
	void requiresAnActiveSessionForBothOperations() throws Exception {
		mvc.perform(get("/api/v1/users/me/groups"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
		mvc.perform(put("/api/v1/users/me/groups/selected").contentType(MediaType.APPLICATION_JSON)
				.content("{\"groupId\":1}"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
	}

	@Test
	void replacesASelectionAfterLeavingAndClearsItWhenNoActiveGroupsRemain() throws Exception {
		long firstGroup = seedGroup(900000001);
		long secondGroup = seedGroup(900000002);
		addMember(firstGroup, 900000003);
		addMember(secondGroup, 900000003);
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		mvc.perform(put("/api/v1/users/me/groups/selected").header("Authorization", authorization)
				.contentType(MediaType.APPLICATION_JSON).content("{\"groupId\":" + firstGroup + "}"))
			.andExpect(status().isOk());
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:group AND user_id=900000003")
				.param("group", firstGroup).update();

		mvc.perform(get("/api/v1/users/me/groups").header("Authorization", authorization))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.selectedGroupId").value(secondGroup))
			.andExpect(jsonPath("$.groups.length()").value(1));

		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:group AND user_id=900000003")
				.param("group", secondGroup).update();
		mvc.perform(get("/api/v1/users/me/groups").header("Authorization", authorization))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.selectedGroupId").doesNotExist())
			.andExpect(jsonPath("$.groups").isEmpty());
	}

	@Test
	void concurrentFirstReadsCreateOneDefaultSelection() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000003);
		var start = new CountDownLatch(1);
		String firstAuthorization = "Bearer " + sessions.issue(900000003).accessToken();
		String secondAuthorization = "Bearer " + sessions.issue(900000003).accessToken();

		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> readWhenReleased(start, firstAuthorization));
			var second = executor.submit(() -> readWhenReleased(start, secondAuthorization));
			start.countDown();
			assertEquals(groupId, first.get().longValue());
			assertEquals(groupId, second.get().longValue());
		}

		assertEquals(1, jdbc.sql("SELECT count(*) FROM user_group_contexts WHERE user_id=900000003")
				.query(Integer.class).single());
	}

	@Test
	void concurrentSelectionsLeaveOneOfTheRequestedGroupsAsTheCurrentChoice() throws Exception {
		long firstGroup = seedGroup(900000001);
		long secondGroup = seedGroup(900000002);
		addMember(firstGroup, 900000003);
		addMember(secondGroup, 900000003);
		var start = new CountDownLatch(1);
		String firstAuthorization = "Bearer " + sessions.issue(900000003).accessToken();
		String secondAuthorization = "Bearer " + sessions.issue(900000003).accessToken();

		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> selectWhenReleased(start, firstAuthorization, firstGroup));
			var second = executor.submit(() -> selectWhenReleased(start, secondAuthorization, secondGroup));
			start.countDown();
			assertEquals(200, first.get());
			assertEquals(200, second.get());
		}

		long selectedGroupId = jdbc.sql("SELECT group_id FROM user_group_contexts WHERE user_id=900000003")
				.query(Long.class).single();
		assertTrue(selectedGroupId == firstGroup || selectedGroupId == secondGroup);
	}

	@Test
	void doesNotChooseAGroupThatLeavesWhileStaleSelectionIsBeingRepaired() throws Exception {
		long previousGroup = seedGroup(900000001);
		long fallbackGroup = seedGroup(900000002);
		long currentGroup = seedGroup(900000004);
		addMember(previousGroup, 900000003);
		addMember(fallbackGroup, 900000003);
		addMember(currentGroup, 900000003);
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();
		mvc.perform(put("/api/v1/users/me/groups/selected").header("Authorization", authorization)
				.contentType(MediaType.APPLICATION_JSON).content("{\"groupId\":" + previousGroup + "}"))
			.andExpect(status().isOk());
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:group AND user_id=900000003")
				.param("group", previousGroup).update();

		try (Connection connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM groups WHERE id=? FOR UPDATE")) {
				lock.setLong(1, currentGroup);
				lock.executeQuery().close();
			}
			try (var executor = Executors.newSingleThreadExecutor()) {
				var pendingRead = executor.submit(() -> mvc.perform(get("/api/v1/users/me/groups")
						.header("Authorization", authorization)).andReturn());
				boolean blocked = waitUntilBlocked(connection);
				if (!blocked) {
					connection.rollback();
					pendingRead.get(5, TimeUnit.SECONDS);
				}
				assertTrue(blocked);
				try (PreparedStatement leave = connection.prepareStatement("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=? AND user_id=900000003")) {
					leave.setLong(1, currentGroup);
					leave.executeUpdate();
				}
				connection.commit();
				MvcResult response = pendingRead.get(5, TimeUnit.SECONDS);
				assertEquals(200, response.getResponse().getStatus());
				assertEquals(fallbackGroup, jdbc.sql("SELECT group_id FROM user_group_contexts WHERE user_id=900000003")
						.query(Long.class).single());
				assertEquals(fallbackGroup, tools.jackson.databind.json.JsonMapper.shared()
						.readTree(response.getResponse().getContentAsString()).path("selectedGroupId").asLong());
				assertEquals(1, tools.jackson.databind.json.JsonMapper.shared()
						.readTree(response.getResponse().getContentAsString()).path("groups").size());
			}
		}

		mvc.perform(get("/api/v1/users/me/groups").header("Authorization", authorization))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.selectedGroupId").value(fallbackGroup))
			.andExpect(jsonPath("$.groups.length()").value(1));
	}

	private boolean waitUntilBlocked(Connection blocker) throws Exception {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (System.nanoTime() < deadline) {
			try (var statement = blocker.createStatement();
					var result = statement.executeQuery("SELECT EXISTS (SELECT 1 FROM pg_stat_activity waiter WHERE waiter.datname=current_database() AND pg_blocking_pids(waiter.pid) @> ARRAY[pg_backend_pid()])")) {
				if (result.next() && result.getBoolean(1)) return true;
			}
			Thread.sleep(10);
		}
		return false;
	}

	private long readWhenReleased(CountDownLatch start, String authorization) {
		try {
			start.await();
			String body = mvc.perform(get("/api/v1/users/me/groups").header("Authorization", authorization))
					.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
			return tools.jackson.databind.json.JsonMapper.shared().readTree(body).path("selectedGroupId").asLong();
		} catch (Exception exception) {
			throw new RuntimeException(exception);
		}
	}

	private int selectWhenReleased(CountDownLatch start, String authorization, long groupId) {
		try {
			start.await();
			return mvc.perform(put("/api/v1/users/me/groups/selected").header("Authorization", authorization)
					.contentType(MediaType.APPLICATION_JSON).content("{\"groupId\":" + groupId + "}"))
					.andReturn().getResponse().getStatus();
		} catch (Exception exception) {
			throw new RuntimeException(exception);
		}
	}
}
