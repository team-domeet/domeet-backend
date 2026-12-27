package com.domeet.backend.domain.region.repository;

import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class RegionSnapshotMigrationPostgresTests {
	@Value("${spring.datasource.url}")
	private String url;
	@Value("${spring.datasource.username}")
	private String username;
	@Value("${spring.datasource.password}")
	private String password;

	@Test
	void upgradesPreviousSchemaWithoutReassigningExistingReferences() throws Exception {
		DataSource dataSource = new DriverManagerDataSource(url, username, password);
		String schema = "region_upgrade_" + UUID.randomUUID().toString().replace("-", "");
		try {
			migrate(dataSource, schema, "48");
			try (var connection = dataSource.getConnection(); var sql = connection.createStatement()) {
				connection.setSchema(schema);
				sql.executeUpdate("""
						INSERT INTO regions(code,name,level,is_active) VALUES
						('legacy-260','이전 지역','EUPMYEONDONG',true),('1144066000','이전 서교동','EUPMYEONDONG',true)
						""");
				sql.executeUpdate("INSERT INTO users(status) VALUES ('ACTIVE')");
				sql.executeUpdate("""
						INSERT INTO user_profiles(user_id,nickname,profile_image_key,gender,region_code,updated_at)
						VALUES (1,'이전회원','profile/test.jpg','MALE','legacy-260',now())
						""");
				sql.executeUpdate("""
						INSERT INTO groups(name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
						VALUES ('이전그룹','1144066000',1,'ACTIVE',gen_random_uuid(),repeat('a',64))
						""");
				sql.executeUpdate("INSERT INTO user_discover_filters(user_id,gender_filter,age_60_plus,updated_at) VALUES (1,'ALL',false,now())");
				sql.executeUpdate("INSERT INTO user_filter_regions VALUES (1,'legacy-260'),(1,'1144066000')");
			}

			migrate(dataSource, schema, "50");
			try (var connection = dataSource.getConnection(); var sql = connection.createStatement()) {
				connection.setSchema(schema);
				try (var result = sql.executeQuery("""
						SELECT u.region_code, g.region_code, r.parent_code,
							(SELECT count(*) FROM user_filter_regions WHERE user_id=1),
							(SELECT count(*) FROM regions), (SELECT count(*) FROM region_boundaries)
						FROM user_profiles u JOIN groups g ON g.leader_user_id=u.user_id
						JOIN regions r ON r.code=g.region_code WHERE u.user_id=1
						""")) {
					assertTrue(result.next());
					assertEquals("legacy-260", result.getString(1));
					assertEquals("1144066000", result.getString(2));
					assertEquals("11440", result.getString(3));
					assertEquals(2, result.getInt(4));
					assertEquals(3832, result.getInt(5));
					assertEquals(3831, result.getInt(6));
				}
			}
		} finally {
			try (var connection = dataSource.getConnection(); var sql = connection.createStatement()) {
				sql.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
			}
		}
	}

	private void migrate(DataSource dataSource, String schema, String target) {
		Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target(target).load().migrate();
	}
}
