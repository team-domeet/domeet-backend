package com.domeet.backend.domain.matching.repository;

import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class MatchVoteMigrationPostgresTests {
	@Autowired
	DataSource dataSource;

	@Test
	void redactsOnlyPreviouslyClosedRoomsWhenUpgradingFromV26() throws Exception {
		String schema = "closed_chat_" + UUID.randomUUID().toString().replace("-", "");
		try (var connection = dataSource.getConnection()) {
			var jdbc = JdbcClient.create(new SingleConnectionDataSource(connection, true));
			String previousSchema = connection.getSchema();
			try {
				migrate(schema, "26");
				connection.setSchema(schema);
				jdbc.sql("INSERT INTO users (id,status) VALUES (1,'ACTIVE')").update();
				jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('closed-test-dong','Test','EUPMYEONDONG',true)").update();
				jdbc.sql("""
						INSERT INTO groups (id,name,region_code,leader_user_id,status,disbanded_at,creation_request_id,creation_request_hash)
						VALUES (1,'Closed','closed-test-dong',1,'DISBANDED',now(),gen_random_uuid(),repeat('a',64)),
						       (2,'Open','closed-test-dong',1,'ACTIVE',NULL,gen_random_uuid(),repeat('b',64))
						""").update();
				jdbc.sql("INSERT INTO group_chat_rooms (id,group_id,created_at) VALUES (1,1,now()),(2,2,now())").update();
				jdbc.sql("""
						INSERT INTO group_chat_members (id,chat_room_id,user_id,joined_at,created_at)
						VALUES (1,1,1,now(),now()),(2,2,1,now(),now())
						""").update();
				jdbc.sql("""
						INSERT INTO chat_messages (id,chat_room_id,sender_participant_id,client_message_id,content,created_at,image_count,image_digest)
						VALUES (1,1,1,gen_random_uuid(),'photo',now(),1,repeat('a',64)),
						       (2,2,2,gen_random_uuid(),'keep',now(),0,NULL)
						""").update();
				jdbc.sql("""
						INSERT INTO chat_message_images (message_id,display_order,width,height,data,created_at)
						VALUES (1,1,1,1,decode('ff','hex'),now())
						""").update();

				migrate(schema, "27");

				assertEquals(1, jdbc.sql("SELECT count(*) FROM chat_messages WHERE id=1 AND is_deleted AND content IS NULL AND image_count=0")
						.query(Integer.class).single());
				assertEquals("keep", jdbc.sql("SELECT content FROM chat_messages WHERE id=2").query(String.class).single());
				assertEquals(0, jdbc.sql("SELECT count(*) FROM chat_message_images").query(Integer.class).single());
			} finally {
				connection.setSchema(previousSchema);
				jdbc.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
			}
		}
	}

	@Test
	void upgradesDatabasesThatPreviouslyAppliedTheVoteIndexAsV22() throws Exception {
		String schema = "match_vote_index_" + UUID.randomUUID().toString().replace("-", "");
		try (var connection = dataSource.getConnection()) {
			var jdbc = JdbcClient.create(new SingleConnectionDataSource(connection, true));
			var previousSchema = connection.getSchema();
			try {
				var flyway = Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("21").load();
				flyway.migrate();
				connection.setSchema(schema);
				jdbc.sql("CREATE INDEX idx_match_votes_user_id_vote_group_id ON match_votes (user_id, match_vote_group_id)").update();
				jdbc.sql("""
						INSERT INTO flyway_schema_history
						(installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)
						VALUES (22, '22', 'index match votes by user', 'SQL',
						'V22__index_match_votes_by_user.sql', 721442363, current_user, 1, true)
						""").update();

				flyway.repair();
				Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
				connection.setSchema(schema);

				assertEquals("add chat participant leave reason", jdbc.sql("SELECT description FROM flyway_schema_history WHERE version='22'")
						.query(String.class).single());
				assertEquals(1, jdbc.sql("SELECT count(*) FROM information_schema.columns WHERE table_schema=:schema AND table_name='group_chat_members' AND column_name='leave_reason'")
						.param("schema", schema).query(Integer.class).single());
				assertEquals(1, jdbc.sql("SELECT count(*) FROM pg_constraint WHERE conname='ck_group_chat_member_leave_reason' AND conrelid=:tableName::regclass")
						.param("tableName", schema + ".group_chat_members").query(Integer.class).single());
				assertTrue(jdbc.sql("SELECT to_regclass(:indexName) IS NOT NULL")
						.param("indexName", schema + ".idx_match_votes_user_id_vote_group_id").query(Boolean.class).single());
			} finally {
				connection.setSchema(previousSchema);
				jdbc.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
			}
		}
	}

	@Test
	void createsOfficialRoomsForExistingMatchedRequestsAndDeduplicatesSharedMembers() throws Exception {
		String schema = "match_official_chat_" + UUID.randomUUID().toString().replace("-", "");
		try (var connection = dataSource.getConnection()) {
			var jdbc = JdbcClient.create(new SingleConnectionDataSource(connection, true));
			var previousSchema = connection.getSchema();
			try {
				migrate(schema, "18");
				connection.setSchema(schema);
				jdbc.sql("INSERT INTO users (status) SELECT 'ACTIVE' FROM generate_series(1,4)").update();
				jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-dong','테스트동','EUPMYEONDONG',true)").update();
				jdbc.sql("""
						INSERT INTO groups (id,name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
						VALUES (1,'그룹1','test-dong',1,'ACTIVE',gen_random_uuid(),repeat('a',64)),
						       (2,'그룹2','test-dong',2,'ACTIVE',gen_random_uuid(),repeat('b',64)),
						       (3,'그룹3','test-dong',4,'ACTIVE',gen_random_uuid(),repeat('c',64))
						""").update();
				jdbc.sql("""
						INSERT INTO match_requests (id,requester_group_id,target_group_id,requested_by,status,started_at,expires_at,vote_ended_at)
						VALUES (1,1,2,1,'MATCHED',now()-interval '2 days',now()-interval '1 day',now()-interval '1 day'),
						       (2,1,3,1,'MATCHED',now()-interval '2 days',now()-interval '1 day',now()-interval '1 day')
						""").update();
				jdbc.sql("INSERT INTO group_members (group_id,user_id,joined_at) VALUES (1,1,now()-interval '3 days'),(1,3,now()-interval '3 days'),(2,2,now()-interval '3 days'),(2,3,now()-interval '3 days')").update();

				migrate(schema, "19");

				assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_rooms WHERE match_request_id=1 AND room_type='OFFICIAL'").query(Integer.class).single());
				assertEquals(3, jdbc.sql("SELECT count(*) FROM group_chat_members member JOIN group_chat_rooms room ON room.id=member.chat_room_id WHERE room.match_request_id=1 AND member.left_at IS NULL").query(Integer.class).single());
				assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_members member JOIN group_chat_rooms room ON room.id=member.chat_room_id WHERE room.match_request_id=1 AND member.user_id=3 AND member.left_at IS NULL").query(Integer.class).single());
				assertEquals(1, jdbc.sql("SELECT count(*) FROM match_success_events WHERE match_request_id=1").query(Integer.class).single());
				assertEquals("ENDED", jdbc.sql("SELECT status FROM match_requests WHERE id=2").query(String.class).single());
				assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_rooms WHERE match_request_id=2 AND closed_at IS NOT NULL").query(Integer.class).single());
				assertEquals(1, jdbc.sql("SELECT count(*) FROM match_success_events WHERE match_request_id=2").query(Integer.class).single());
			} finally {
				connection.setSchema(previousSchema);
				jdbc.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
			}
		}
	}

	@Test
	void reconcilesQualifiedActiveVotingRequestsWhenSuccessRulesAreRolledOut() throws Exception {
		String schema = "match_vote_success_" + UUID.randomUUID().toString().replace("-", "");
		try (var connection = dataSource.getConnection()) {
			var jdbc = JdbcClient.create(new SingleConnectionDataSource(connection, true));
			var previousSchema = connection.getSchema();
			try {
				migrate(schema, "17");
				connection.setSchema(schema);
				jdbc.sql("INSERT INTO users (status) SELECT 'ACTIVE' FROM generate_series(1,13)").update();
				jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-dong','테스트동','EUPMYEONDONG',true)").update();
				jdbc.sql("""
						INSERT INTO groups (id,name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
						SELECT id,'투표 그룹','test-dong',id,'ACTIVE',gen_random_uuid(),repeat('a',64)
						FROM generate_series(1,6) AS id
						""").update();
				jdbc.sql("""
						INSERT INTO match_requests (id,requester_group_id,target_group_id,requested_by,status,started_at,expires_at)
						VALUES (1,1,2,1,'VOTING',statement_timestamp()-interval '1 hour',statement_timestamp()+interval '23 hours'),
						       (2,3,4,5,'VOTING',statement_timestamp()-interval '1 hour',statement_timestamp()+interval '23 hours'),
						       (3,5,6,10,'VOTING',statement_timestamp()-interval '25 hours',statement_timestamp()-interval '1 hour')
						""").update();
				jdbc.sql("""
						INSERT INTO match_vote_groups (id,match_request_id,group_id,status)
						VALUES (1,1,1,'VOTING'),(2,1,2,'VOTING'),(3,2,3,'VOTING'),
						       (4,2,4,'VOTING'),(5,3,5,'VOTING'),(6,3,6,'VOTING')
						""").update();
				jdbc.sql("""
						INSERT INTO group_members (group_id,user_id,joined_at)
						VALUES (1,1,now()),(1,2,now()),(2,3,now()),(2,4,now()),
						       (3,5,now()),(3,6,now()),(3,7,now()),(4,8,now()),(4,9,now()),
						       (5,10,now()),(5,11,now()),(6,12,now()),(6,13,now())
						""").update();
				jdbc.sql("""
						INSERT INTO match_vote_eligibilities (match_vote_group_id,group_member_id,user_id,is_eligible)
						SELECT g.id,m.id,m.user_id,true FROM match_vote_groups g
						JOIN group_members m ON m.group_id=g.group_id
						""").update();
				jdbc.sql("""
						INSERT INTO match_votes (match_vote_group_id,user_id,choice)
						VALUES (1,1,'APPROVE'),(2,3,'APPROVE'),(3,5,'APPROVE'),
						       (4,8,'APPROVE'),(5,10,'APPROVE'),(6,12,'APPROVE')
						""").update();

				migrate(schema, "18");

				assertEquals("MATCHED", jdbc.sql("SELECT status FROM match_requests WHERE id=1").query(String.class).single());
				assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=1 AND status='PASSED' AND passed_at IS NOT NULL")
						.query(Integer.class).single());
				assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups g JOIN match_requests r ON r.id=g.match_request_id WHERE g.match_request_id=1 AND g.passed_at=r.vote_ended_at")
						.query(Integer.class).single());
				assertEquals("VOTING", jdbc.sql("SELECT status FROM match_requests WHERE id=2").query(String.class).single());
				assertEquals("VOTING", jdbc.sql("SELECT status FROM match_requests WHERE id=3").query(String.class).single());
			} finally {
				connection.setSchema(previousSchema);
				jdbc.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
			}
		}
	}

	@Test
	void upgradesActiveSnapshotsUsingMembershipHistoryAndFailsBothVoteGroups() throws Exception {
		String schema = "match_vote_" + UUID.randomUUID().toString().replace("-", "");
		try (var connection = dataSource.getConnection()) {
			var jdbc = JdbcClient.create(new SingleConnectionDataSource(connection, true));
			var previousSchema = connection.getSchema();
			try {
				migrate(schema, "13");
				connection.setSchema(schema);
				jdbc.sql("INSERT INTO users (status) SELECT 'ACTIVE' FROM generate_series(1,6)").update();
				jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-dong','테스트동','EUPMYEONDONG',true)").update();
				jdbc.sql("""
						INSERT INTO groups (id,name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
						SELECT id,'투표 그룹','test-dong',1,'ACTIVE',gen_random_uuid(),repeat('a',64)
						FROM generate_series(1,3) AS id
						""").update();
				jdbc.sql("""
						INSERT INTO match_requests (id,requester_group_id,target_group_id,requested_by,status,started_at,expires_at)
						VALUES (1,1,2,1,'VOTING',now()-interval '4 hours',now()+interval '20 hours'),
						       (2,1,3,1,'VOTING',now()-interval '3 days',now()-interval '2 days')
						""").update();
				jdbc.sql("""
						INSERT INTO match_vote_groups (id,match_request_id,group_id,status)
						VALUES (1,1,1,'VOTING'),(2,1,2,'VOTING'),(3,2,1,'VOTING'),(4,2,3,'VOTING')
						""").update();
				jdbc.sql("""
						INSERT INTO group_members (id,group_id,user_id,joined_at,left_at,leave_reason)
						VALUES (1,1,1,now()-interval '5 days',NULL,NULL),
						       (2,1,2,now()-interval '5 days',now()-interval '3 hours','VOLUNTARY'),
						       (3,1,2,now()-interval '2 hours',NULL,NULL),
						       (4,1,3,now()-interval '5 days',NULL,NULL),
						       (5,2,3,now()-interval '2 hours',now()-interval '1 hour','VOLUNTARY'),
						       (6,2,4,now()-interval '5 days',NULL,NULL),
						       (7,2,5,now()-interval '5 days',NULL,NULL),
						       (8,2,1,now()-interval '5 days',now()-interval '5 hours','VOLUNTARY'),
						       (9,1,6,now()-interval '5 days',NULL,NULL),
						       (10,2,6,now()-interval '5 days',NULL,NULL)
						""").update();
				jdbc.sql("""
						INSERT INTO match_vote_eligibilities (id,match_vote_group_id,group_member_id,user_id,is_eligible)
						VALUES (1,1,1,1,true),(2,1,2,2,true),(3,1,4,3,true),(4,2,6,4,true),(5,2,7,5,true),
						       (6,3,2,2,true),(7,1,9,6,true),(8,2,10,6,true)
						""").update();

				migrate(schema, "14");

				assertEquals("GROUP_LEFT", jdbc.sql("SELECT coalesce(invalid_reason,'') FROM match_vote_eligibilities WHERE id=2")
						.query(String.class).single());
				assertEquals("COMMON_MEMBER", jdbc.sql("SELECT coalesce(invalid_reason,'') FROM match_vote_eligibilities WHERE id=3")
						.query(String.class).single());
				assertTrue(jdbc.sql("""
						SELECT e.invalidated_at=m.left_at FROM match_vote_eligibilities e
						JOIN group_members m ON m.id=e.group_member_id WHERE e.id=2
						""").query(Boolean.class).single());
				assertTrue(jdbc.sql("""
						SELECT e.invalidated_at=m.joined_at FROM match_vote_eligibilities e
						JOIN group_members m ON m.user_id=e.user_id AND m.group_id=2 WHERE e.id=3
						""").query(Boolean.class).single());
				assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_eligibilities WHERE user_id=6 AND invalid_reason='COMMON_MEMBER'")
						.query(Integer.class).single());
				assertEquals(4, jdbc.sql("SELECT count(*) FROM match_vote_eligibilities WHERE NOT is_eligible AND invalidated_at IS NOT NULL")
						.query(Integer.class).single());
				assertTrue(jdbc.sql("""
						SELECT status='FAILED' AND failure_reason='INSUFFICIENT_VOTERS' AND vote_ended_at=ended_at
						FROM match_requests WHERE id=1
						""").query(Boolean.class).single());
				assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=1 AND status='FAILED'")
						.query(Integer.class).single());
				assertEquals("VOTING", jdbc.sql("SELECT status FROM match_requests WHERE id=2").query(String.class).single());
			} finally {
				connection.setSchema(previousSchema);
				jdbc.sql("DROP SCHEMA IF EXISTS " + schema + " CASCADE").update();
			}
		}
	}

	private void migrate(String schema, String target) {
		Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target(target).load().migrate();
	}
}
