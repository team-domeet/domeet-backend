package com.domeet.backend.domain.matching.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "match_success_events")
public class MatchSuccessEvent {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "match_request_id", nullable = false, updatable = false)
	private long matchRequestId;
	@Column(name = "event_type", nullable = false, updatable = false, length = 30)
	private String eventType;
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected MatchSuccessEvent() {
	}

	public MatchSuccessEvent(long matchRequestId, Instant createdAt) {
		this.matchRequestId = matchRequestId;
		this.eventType = "MATCH_SUCCEEDED";
		this.createdAt = createdAt;
	}
}
