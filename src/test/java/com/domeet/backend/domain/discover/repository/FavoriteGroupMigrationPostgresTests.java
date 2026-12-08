package com.domeet.backend.domain.discover.repository;

import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class FavoriteGroupMigrationPostgresTests {

	@Value("${spring.datasource.url}")
	private String url;
	@Value("${spring.datasource.username}")
	private String username;
	@Value("${spring.datasource.password}")
	private String password;

	@Test
	void createsFavoriteGroupsWithCompositePrimaryKeyForeignKeysAndDefaultTimestamp() throws Exception {
		DataSource dataSource = new DriverManagerDataSource(url, username, password);
		String schema = "favorite_groups_" + UUID.randomUUID().toString().replace("-", "");
		try {
			migration(dataSource, schema, "11").migrate();
			long groupId;
			try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				connection.setSchema(schema);
				statement.executeUpdate("INSERT INTO users (status) VALUES ('ACTIVE')");
				statement.executeUpdate("INSERT INTO regions (code,name,level,is_active) VALUES ('favorite-dong','테스트동','EUPMYEONDONG',true)");
				statement.executeUpdate("""
						INSERT INTO groups (name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
						VALUES ('관심 그룹','favorite-dong',1,'ACTIVE',gen_random_uuid(),repeat('a',64))
						""");
				try (var result = statement.executeQuery("SELECT id FROM groups")) {
					assertTrue(result.next());
					groupId = result.getLong(1);
				}
			}

			assertEquals(1, migration(dataSource, schema, "12").migrate().migrationsExecuted);
			migration(dataSource, schema, "12").validate();
			try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				connection.setSchema(schema);
				statement.executeUpdate("INSERT INTO favorite_groups (user_id,group_id) VALUES (1," + groupId + ")");
				assertThrows(SQLException.class, () -> statement.executeUpdate(
						"INSERT INTO favorite_groups (user_id,group_id) VALUES (1," + groupId + ")"));
				try (var result = statement.executeQuery("SELECT created_at FROM favorite_groups WHERE user_id=1 AND group_id=" + groupId)) {
					assertTrue(result.next());
					assertNotNull(result.getTimestamp(1));
				}
				assertThrows(SQLException.class,
						() -> statement.executeUpdate("INSERT INTO favorite_groups (user_id,group_id) VALUES (999," + groupId + ")"));
				assertThrows(SQLException.class,
						() -> statement.executeUpdate("INSERT INTO favorite_groups (user_id,group_id) VALUES (1,999)"));
			}
		} finally {
			try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
				statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
			}
		}
	}

	private Flyway migration(DataSource dataSource, String schema, String target) {
		return Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
				.locations("classpath:db/migration").target(target).load();
	}
}
