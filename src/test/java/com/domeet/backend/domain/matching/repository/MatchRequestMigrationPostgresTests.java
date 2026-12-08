package com.domeet.backend.domain.matching.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class MatchRequestMigrationPostgresTests {

	@Autowired
	JdbcClient jdbc;

	@Test
	void createsMatchRequestVoteGroupAndEligibilityTablesWithConcurrencyIndexes() {
		assertTrue(tableExists("match_requests"));
		assertTrue(tableExists("match_vote_groups"));
		assertTrue(tableExists("match_vote_eligibilities"));
		assertTrue(indexExists("uq_match_requests_active_group_pair"));
		assertTrue(indexExists("idx_match_requests_active_requester_group"));
		assertTrue(indexExists("idx_match_requests_active_target_group"));
	}

	private boolean tableExists(String name) {
		return jdbc.sql("SELECT to_regclass(:name) IS NOT NULL")
				.param("name", "public." + name).query(Boolean.class).single();
	}

	private boolean indexExists(String name) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='public' AND indexname=:name)")
				.param("name", name).query(Boolean.class).single();
	}
}
