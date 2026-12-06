package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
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
class GroupCreationPostgresTests {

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
		boolean groupsExist = jdbc.sql("SELECT to_regclass('groups') IS NOT NULL").query(Boolean.class).single();
		if (groupsExist) {
			jdbc.sql("DELETE FROM group_interests WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			jdbc.sql("DELETE FROM group_members WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			jdbc.sql("DELETE FROM groups WHERE region_code LIKE 'test-g34%'").update();
		}
		jdbc.sql("DELETE FROM user_sessions WHERE user_id BETWEEN 900000001 AND 900000003").update();
		jdbc.sql("DELETE FROM users WHERE id BETWEEN 900000001 AND 900000003").update();
		for (long id = 900000001; id <= 900000003; id++) {
			jdbc.sql("INSERT INTO users (id, status) OVERRIDING SYSTEM VALUE VALUES (:id, 'ACTIVE')").param("id", id).update();
		}
		jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-g34-dong','테스트동','EUPMYEONDONG',true) ON CONFLICT (code) DO UPDATE SET is_active=true").update();
		jdbc.sql("INSERT INTO interests (id,name,display_order,is_active) VALUES (31001,'관심1',1,true),(31002,'관심2',2,true) ON CONFLICT (id) DO UPDATE SET is_active=true").update();
	}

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

	private int groupCount() {
		return jdbc.sql("SELECT count(*) FROM groups WHERE region_code='test-g34-dong'").query(Integer.class).single();
	}

	private org.springframework.test.web.servlet.ResultActions request(long userId, String key, Map<String, Object> payload) throws Exception {
		return mvc.perform(post("/api/v1/groups").header("Authorization", "Bearer " + sessions.issue(userId).accessToken())
				.header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(payload)));
	}

	private static Map<String, Object> payload() {
		var body = new LinkedHashMap<String, Object>();
		body.put("name", "우리 그룹");
		body.put("description", "소개");
		body.put("regionCode", "test-g34-dong");
		body.put("interestIds", List.of(31001, 31002));
		return body;
	}

	private static Map<String, Object> changed(String field, Object value) {
		var body = payload();
		body.put(field, value);
		return body;
	}

}
