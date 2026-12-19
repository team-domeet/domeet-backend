package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.service.GroupChatCreator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class GroupTestSupport {

	@Autowired
	protected MockMvc mvc;
	@Autowired
	protected JdbcClient jdbc;
	@Autowired
	protected LoginSessionService sessions;

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@BeforeEach
	void fixtures() {
		jdbc.sql("DELETE FROM notifications WHERE user_id BETWEEN 900000001 AND 900000020").update();
		boolean groupsExist = jdbc.sql("SELECT to_regclass('groups') IS NOT NULL").query(Boolean.class).single();
		if (groupsExist) {
			jdbc.sql("DELETE FROM favorite_groups WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			if (jdbc.sql("SELECT to_regclass('user_group_contexts') IS NOT NULL").query(Boolean.class).single()) {
				jdbc.sql("DELETE FROM user_group_contexts WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			}
			if (jdbc.sql("SELECT to_regclass('chat_messages') IS NOT NULL").query(Boolean.class).single()) {
				jdbc.sql("""
						DELETE FROM chat_messages WHERE chat_room_id IN (
							SELECT r.id FROM group_chat_rooms r JOIN groups g ON g.id=r.group_id
							WHERE g.region_code LIKE 'test-g34%'
						)
						""").update();
			}
			if (jdbc.sql("SELECT to_regclass('group_chat_members') IS NOT NULL").query(Boolean.class).single()) {
				jdbc.sql("DELETE FROM group_chat_members WHERE chat_room_id IN (SELECT id FROM group_chat_rooms WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%'))").update();
				jdbc.sql("DELETE FROM group_chat_rooms WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			}
			if (jdbc.sql("SELECT to_regclass('group_leadership_delegations') IS NOT NULL").query(Boolean.class).single()) {
				jdbc.sql("DELETE FROM group_leadership_delegations WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			}
			if (jdbc.sql("SELECT to_regclass('group_invitations') IS NOT NULL").query(Boolean.class).single()) {
				jdbc.sql("DELETE FROM group_invitations WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			}
			jdbc.sql("DELETE FROM group_interests WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			jdbc.sql("DELETE FROM group_members WHERE group_id IN (SELECT id FROM groups WHERE region_code LIKE 'test-g34%')").update();
			jdbc.sql("DELETE FROM groups WHERE region_code LIKE 'test-g34%'").update();
		}
		jdbc.sql("DELETE FROM interests WHERE id BETWEEN 31003 AND 31006").update();
		jdbc.sql("DELETE FROM user_sessions WHERE user_id BETWEEN 900000001 AND 900000020").update();
		jdbc.sql("DELETE FROM user_interests WHERE user_id BETWEEN 900000001 AND 900000020").update();
		jdbc.sql("DELETE FROM user_profiles WHERE user_id BETWEEN 900000001 AND 900000020").update();
		jdbc.sql("DELETE FROM reports WHERE reporter_user_id BETWEEN 900000001 AND 900000020").update();
		jdbc.sql("DELETE FROM users WHERE id BETWEEN 900000001 AND 900000020").update();
		for (long id = 900000001; id <= 900000020; id++) {
			jdbc.sql("INSERT INTO users (id, status) OVERRIDING SYSTEM VALUE VALUES (:id, 'ACTIVE')").param("id", id).update();
		}
		jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-g34-dong','테스트동','EUPMYEONDONG',true) ON CONFLICT (code) DO UPDATE SET name='테스트동',is_active=true").update();
		jdbc.sql("INSERT INTO interests (id,name,display_order,is_active) VALUES (31001,'관심1',1,true),(31002,'관심2',2,true),(31006,'탐색 fixture',6,true) ON CONFLICT (id) DO UPDATE SET name=excluded.name, display_order=excluded.display_order, is_active=true").update();
	}

	protected int groupCount() {
		return jdbc.sql("SELECT count(*) FROM groups WHERE region_code='test-g34-dong'").query(Integer.class).single();
	}

	protected ResultActions request(long userId, String key, Map<String, Object> payload) throws Exception {
		return mvc.perform(post("/api/v1/groups").header("Authorization", "Bearer " + sessions.issue(userId).accessToken())
				.header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(payload)));
	}

	protected static Map<String, Object> payload() {
		var body = new LinkedHashMap<String, Object>();
		body.put("name", "우리 그룹");
		body.put("description", "소개");
		body.put("regionCode", "test-g34-dong");
		body.put("interestIds", List.of(31001, 31002));
		return body;
	}

	protected static Map<String, Object> changed(String field, Object value) {
		var body = payload();
		body.put(field, value);
		return body;
	}

	@Autowired
	private GroupChatCreator chats;

	protected long seedGroupWithChat(long leaderId) {
		long groupId = seedGroup(leaderId);
		chats.create(groupId, leaderId);
		return groupId;
	}

	protected long seedGroup(long leaderId) {
		long id = jdbc.sql("""
				INSERT INTO groups (name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
				VALUES ('기존 그룹','test-g34-dong',:leader,'ACTIVE',:key,:hash) RETURNING id
				""").param("leader", leaderId).param("key", UUID.randomUUID()).param("hash", "a".repeat(64))
				.query(Long.class).single();
		addMember(id, leaderId);
		return id;
	}

	protected void addMember(long groupId, long userId) {
		jdbc.sql("INSERT INTO group_members (group_id,user_id,joined_at) VALUES (:groupId,:userId,statement_timestamp())")
				.param("groupId", groupId).param("userId", userId).update();
	}

	protected void seedMemberships(int count) {
		for (int i = 0; i < count; i++) {
			addMember(seedGroup(900000002L + i / 3), 900000001);
		}
	}

}
