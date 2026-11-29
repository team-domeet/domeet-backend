package com.domeet.backend.global.persistence;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.springframework.stereotype.Repository;

@Repository
public class DatabaseClock {

	private final EntityManager entities;

	public DatabaseClock(EntityManager entities) {
		this.entities = entities;
	}

	public Instant transactionTime() {
		return (Instant) entities.createNativeQuery("SELECT CURRENT_TIMESTAMP", Instant.class).getSingleResult();
	}

	public Instant statementTime() {
		return (Instant) entities.createNativeQuery("SELECT statement_timestamp()", Instant.class).getSingleResult();
	}
}
