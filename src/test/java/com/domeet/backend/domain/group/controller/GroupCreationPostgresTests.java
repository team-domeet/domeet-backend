package com.domeet.backend.domain.group.controller;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

@SpringBootTest(properties = {
		"domeet.group.mock.allowed-user-ids=900000001,900000002",
		"domeet.group.mock.photo-owners=group-fixture/first.jpg=900000001"
})
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupCreationPostgresTests extends GroupTestSupport {

	@Test
	void createsGroupWithCreatorAndInterests() throws Exception {
		String token = sessions.issue(900000001).accessToken();
		var response = mvc.perform(post("/api/v1/groups")
				.header("Authorization", "Bearer " + token)
				.header("Idempotency-Key", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"  우리 그룹  ","description":"소개","regionCode":"test-g34-dong","interestIds":[31002,31001]}
						"""))
				.andExpect(status().isCreated()).andReturn().getResponse();
		var body = JsonMapper.shared().readTree(response.getContentAsString());
		assertEquals(2, body.size());
		long id = body.get("id").asLong();
		assertEquals("우리 그룹", jdbc.sql("SELECT name FROM groups WHERE id=:id").param("id", id).query(String.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:id AND user_id=900000001 AND left_at IS NULL").param("id", id).query(Integer.class).single());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM group_interests WHERE group_id=:id").param("id", id).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_rooms WHERE group_id=:id").param("id", id).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_members m JOIN group_chat_rooms r ON r.id=m.chat_room_id WHERE r.group_id=:id AND m.user_id=900000001 AND m.left_at IS NULL")
				.param("id", id).query(Integer.class).single());
	}

	@Test
	void rejectsMissingAuthentication() throws Exception {
		mvc.perform(post("/api/v1/groups").header("Idempotency-Key", UUID.randomUUID())
				.contentType(MediaType.APPLICATION_JSON).content(JsonMapper.shared().writeValueAsString(payload())))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
	}

	@Test
	void rejectsMemberOutsideExplicitFixture() throws Exception {
		request(900000003, UUID.randomUUID().toString(), payload())
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("GROUP_CREATION_FORBIDDEN"));
	}

	@ParameterizedTest
	@MethodSource("invalidPayloads")
	void rejectsInvalidPayload(Map<String, Object> payload) throws Exception {
		request(900000001, UUID.randomUUID().toString(), payload).andExpect(status().isBadRequest());
	}

	static Stream<Map<String, Object>> invalidPayloads() {
		return Stream.of(
				changed("name", " "), changed("name", "가"), changed("name", "가".repeat(21)),
				changed("name", null), changed("description", "가".repeat(201)),
				changed("interestIds", List.of()), changed("interestIds", List.of(31001, 31001)),
				changed("interestIds", List.of(31001, 31002, 31003, 31004, 31005, 31006)),
				changed("interestIds", List.of(31003)), changed("interestIds", null),
				changed("regionCode", "unknown"), changed("regionCode", null),
				changed("profileImageKey", "https://example.com/image.jpg"),
				changed("profileImageKey", "../private.jpg"), changed("profileImageKey", "/private.jpg"),
				changed("profileImageKey", "group-fixture/other.jpg"));
	}

	@Test
	void acceptsOwnedOptionalPhotoAndUnicodeNameBoundary() throws Exception {
		var payload = changed("name", "😀".repeat(20));
		payload.put("description", "가".repeat(200));
		payload.put("profileImageKey", "group-fixture/first.jpg");
		request(900000001, UUID.randomUUID().toString(), payload).andExpect(status().isCreated())
				.andExpect(header().string("Cache-Control", "no-store"));
	}

	@Test
	void reusesCreationReceiptBeforeCheckingLeadershipLimit() throws Exception {
		String key = UUID.randomUUID().toString();
		String first = request(900000001, key, payload()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isCreated());
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isCreated());
		String replay = request(900000001, key, changed("interestIds", List.of(31002, 31001)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		assertEquals(first, replay);
		assertEquals(3, groupCount());
		assertEquals(3, jdbc.sql("SELECT count(*) FROM group_chat_rooms").query(Integer.class).single());
		assertEquals(3, jdbc.sql("SELECT count(*) FROM group_chat_members WHERE left_at IS NULL").query(Integer.class).single());
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_LEADERSHIP_LIMIT_EXCEEDED"));
	}

	@Test
	void rejectsChangedRequestAndAnotherMemberReusingTheKey() throws Exception {
		String key = UUID.randomUUID().toString();
		request(900000001, key, payload()).andExpect(status().isCreated());
		request(900000001, key, changed("name", "다른 이름")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_CREATION_REQUEST_CONFLICT"));
		request(900000002, key, payload()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_CREATION_REQUEST_CONFLICT"));
		assertEquals(1, groupCount());
	}


	@Test
	void acceptsOneAndFiveActiveInterests() throws Exception {
		jdbc.sql("INSERT INTO interests (id,name,display_order,is_active) VALUES (31003,'관심3',3,true),(31004,'관심4',4,true),(31005,'관심5',5,true)").update();
		request(900000001, UUID.randomUUID().toString(), changed("interestIds", List.of(31001))).andExpect(status().isCreated());
		request(900000001, UUID.randomUUID().toString(), changed("interestIds", List.of(31001,31002,31003,31004,31005))).andExpect(status().isCreated());
	}

	@Test
	void rejectsAnotherMembersOwnedPhoto() throws Exception {
		request(900000002, UUID.randomUUID().toString(), changed("profileImageKey", "group-fixture/first.jpg"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_GROUP_PHOTO"));
	}

}
