package com.domeet.backend.domain.group.repository;

import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class GroupMigrationPostgresTests {

	@Value("${spring.datasource.url}")
	private String url;
	@Value("${spring.datasource.username}")
	private String username;
	@Value("${spring.datasource.password}")
	private String password;
	private DataSource dataSource;

	@Test
	void upgradesExistingV6WithoutChangingAccountData() throws Exception {
		dataSource = new DriverManagerDataSource(url, username, password);
		String schema = "group_upgrade_" + UUID.randomUUID().toString().replace("-", "");
		try {
			migration(schema, "6").migrate();
			try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				connection.setSchema(schema);
				statement.executeUpdate("INSERT INTO users (status,birth_year) VALUES ('ACTIVE',2000)");
				statement.executeUpdate("INSERT INTO regions (code,name,level,is_active) VALUES ('upgrade-dong','테스트동','EUPMYEONDONG',true)");
			}
			assertEquals(1, migration(schema, "7").migrate().migrationsExecuted);
			migration(schema, "7").validate();
			try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				connection.setSchema(schema);
				try (var result = statement.executeQuery("SELECT count(*) FROM users WHERE status='ACTIVE' AND birth_year=2000")) {
					assertTrue(result.next());
					assertEquals(1, result.getInt(1));
				}
				statement.executeUpdate("""
						INSERT INTO groups (name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
						SELECT '업그레이드 그룹','upgrade-dong',id,'ACTIVE',gen_random_uuid(),repeat('a',64) FROM users
						""");
				statement.executeUpdate("INSERT INTO group_members (group_id,user_id,joined_at) SELECT id,leader_user_id,statement_timestamp() FROM groups");
				try (var result = statement.executeQuery("SELECT count(*) FROM group_members")) {
					assertTrue(result.next());
					assertEquals(1, result.getInt(1));
				}
			}
		} finally {
			try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
			}
		}
	}

	private Flyway migration(String schema, String target) {
		return Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
				.locations("classpath:db/migration").target(target).load();
	}
}
