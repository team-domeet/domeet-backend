package com.domeet.backend.domain.group.controller;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@AutoConfigureMockMvc
class GroupSchemaPostgresTests extends GroupTestSupport {

	@Test
	void partialUniqueAllowsHistoryButRejectsTwoActiveMemberships() {
		long groupId = seedGroup(900000001);
		assertThrows(DataIntegrityViolationException.class, () -> addMember(groupId, 900000001));
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(),leave_reason='LEFT' WHERE group_id=:id")
				.param("id", groupId).update();
		addMember(groupId, 900000001);
		assertEquals(2, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:id").param("id", groupId).query(Integer.class).single());
	}

	@Test
	void rejectsOrphanReferencesAndDuplicateInterests() {
		long id = seedGroup(900000001);
		assertThrows(DataIntegrityViolationException.class, () -> addMember(Long.MAX_VALUE, 900000001));
		assertThrows(DataIntegrityViolationException.class, () -> addMember(id, Long.MAX_VALUE));
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("INSERT INTO group_interests VALUES (:id,31003)").param("id", id).update());
		jdbc.sql("INSERT INTO group_interests VALUES (:id,31001)").param("id", id).update();
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("INSERT INTO group_interests VALUES (:id,31001)").param("id", id).update());
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("DELETE FROM groups WHERE id=:id").param("id", id).update());
	}

	@Test
	void rejectsInvalidGroupStateNameAndRequestKey() {
		long id = seedGroup(900000001);
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("UPDATE groups SET name='가' WHERE id=:id").param("id", id).update());
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("UPDATE groups SET status='UNKNOWN' WHERE id=:id").param("id", id).update());
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("UPDATE groups SET status='DISBANDED' WHERE id=:id").param("id", id).update());
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("UPDATE groups SET creation_request_hash='not-a-hash' WHERE id=:id").param("id", id).update());
		UUID key = jdbc.sql("SELECT creation_request_id FROM groups WHERE id=:id").param("id", id).query(UUID.class).single();
		long other = seedGroup(900000002);
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("UPDATE groups SET creation_request_id=:key WHERE id=:id")
				.param("key", key).param("id", other).update());
	}
}
