package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.service.GroupInformationUpdateEffects;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.photo-owners=group-fixture/first.jpg=900000001")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupUpdatePostgresTests extends GroupTestSupport {

	@MockitoBean
	private GroupInformationUpdateEffects effects;

	@Test
	void groupLeaderReplacesGroupInformation() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("INSERT INTO group_interests (group_id,interest_id) VALUES (:groupId,31002)").param("groupId", groupId).update();
		var request = updateRequest("새 그룹", "새 소개", null, "test-g34-dong", List.of(31001));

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
	void nullableInformationCanBeClearedAndInterestsAreReplaced() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("UPDATE groups SET description='기존 소개',profile_image_key='group-fixture/first.jpg' WHERE id=:id").param("id", groupId).update();
		jdbc.sql("INSERT INTO group_interests (group_id,interest_id) VALUES (:groupId,31002)").param("groupId", groupId).update();
		var request = new LinkedHashMap<String, Object>();
		request.put("name", "새 그룹");
		request.put("description", null);
		request.put("profileImageKey", null);
		request.put("regionCode", "test-g34-dong");
		request.put("interestIds", List.of(31001));

		update(groupId, 900000001, request)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.description").value(nullValue()))
				.andExpect(jsonPath("$.profileImageKey").value(nullValue()))
				.andExpect(jsonPath("$.interests.length()").value(1))
				.andExpect(jsonPath("$.interests[0].id").value(31001));

		assertNull(jdbc.sql("SELECT description FROM groups WHERE id=:id").param("id", groupId).query(String.class).optional().orElse(null));
		assertNull(jdbc.sql("SELECT profile_image_key FROM groups WHERE id=:id").param("id", groupId).query(String.class).optional().orElse(null));
		assertEquals(List.of((short) 31001), jdbc.sql("SELECT interest_id FROM group_interests WHERE group_id=:id ORDER BY interest_id")
				.param("id", groupId).query(Short.class).list());
	}

	@ParameterizedTest
	@MethodSource("invalidUpdates")
	void rejectsInvalidGroupInformation(Map<String, Object> request, String code) throws Exception {
		long groupId = seedGroup(900000001);
		update(groupId, 900000001, request).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
		assertEquals("기존 그룹", jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
	}

	static Stream<org.junit.jupiter.params.provider.Arguments> invalidUpdates() {
		return Stream.of(
				org.junit.jupiter.params.provider.Arguments.of(updateRequest(" ", null, null, "test-g34-dong", List.of(31001)), "INVALID_REQUEST"),
				org.junit.jupiter.params.provider.Arguments.of(updateRequest("새 그룹", null, null, "unknown-dong", List.of(31001)), "INVALID_GROUP_REGION"),
				org.junit.jupiter.params.provider.Arguments.of(updateRequest("새 그룹", null, null, "test-g34-dong", List.of(31003)), "INVALID_GROUP_INTERESTS"),
				org.junit.jupiter.params.provider.Arguments.of(updateRequest("새 그룹", null, "group-fixture/unowned.jpg", "test-g34-dong", List.of(31001)), "INVALID_GROUP_PHOTO"));
	}

	private org.springframework.test.web.servlet.ResultActions update(long groupId, long userId, Map<String, Object> request) throws Exception {
		return mvc.perform(put("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(userId).accessToken())
				.contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(request)));
	}

	private static Map<String, Object> updateRequest(String name, String description, String profileImageKey,
			String regionCode, List<Integer> interestIds) {
		var request = new LinkedHashMap<String, Object>();
		request.put("name", name);
		request.put("description", description);
		request.put("profileImageKey", profileImageKey);
		request.put("regionCode", regionCode);
		request.put("interestIds", interestIds);
		return request;
	}

	@Test
	void nonLeaderCannotUpdateGroupInformation() throws Exception {
		long groupId = seedGroup(900000001);
		addMember(groupId, 900000002);
		var request = updateRequest("새 그룹", null, null, "test-g34-dong", List.of(31001));

		mvc.perform(put("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken())
				.contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(request)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("GROUP_UPDATE_FORBIDDEN"));

		assertEquals("기존 그룹", jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
	}

	@Test
	void changedInformationRequestsVoteUpdateEffect() throws Exception {
		long groupId = seedGroup(900000001);
		var request = updateRequest("새 그룹", null, null, "test-g34-dong", List.of(31001));

		update(groupId, 900000001, request).andExpect(status().isOk());

		verify(effects).notifyActiveVoteParticipants(eq(groupId), any(Instant.class));
	}

	@Test
	void unchangedInformationDoesNotRequestVoteUpdateEffect() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("INSERT INTO group_interests (group_id,interest_id) VALUES (:groupId,31001)").param("groupId", groupId).update();
		var request = updateRequest("기존 그룹", null, null, "test-g34-dong", List.of(31001));

		update(groupId, 900000001, request).andExpect(status().isOk());

		verifyNoInteractions(effects);
	}

	@Test
	void rollsBackInformationWhenVoteUpdateEffectFails() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("INSERT INTO group_interests (group_id,interest_id) VALUES (:groupId,31002)").param("groupId", groupId).update();
		doThrow(new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE))
				.when(effects).notifyActiveVoteParticipants(eq(groupId), any(Instant.class));
		var request = updateRequest("새 그룹", null, null, "test-g34-dong", List.of(31001));

		update(groupId, 900000001, request).andExpect(status().isServiceUnavailable());

		assertEquals("기존 그룹", jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
		assertEquals(List.of((short) 31002), jdbc.sql("SELECT interest_id FROM group_interests WHERE group_id=:id")
				.param("id", groupId).query(Short.class).list());
	}

	@ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"description", "profileImageKey"})
	void rejectsOmittedNullableFields(String omittedField) throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("UPDATE groups SET description='기존 소개',profile_image_key='group-fixture/first.jpg' WHERE id=:id").param("id", groupId).update();
		var request = new LinkedHashMap<String, Object>();
		request.put("name", "새 그룹");
		request.put("description", "새 소개");
		request.put("profileImageKey", "group-fixture/first.jpg");
		request.put("regionCode", "test-g34-dong");
		request.put("interestIds", List.of(31001));
		request.remove(omittedField);

		update(groupId, 900000001, request).andExpect(status().isBadRequest());

		assertEquals("기존 소개", jdbc.sql("SELECT description FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
		assertEquals("group-fixture/first.jpg", jdbc.sql("SELECT profile_image_key FROM groups WHERE id=:id").param("id", groupId).query(String.class).single());
	}
}
