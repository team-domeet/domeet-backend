package com.domeet.backend.domain.notification.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "notification_events")
public class NotificationEvent {
	public static final String MATCH_SUCCEEDED = "MATCH_SUCCEEDED";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private String eventKey;
	private String type;
	private String referenceType;
	private Long referenceId;
	private Instant createdAt;
	private Instant processedAt;

	protected NotificationEvent() {
	}

	public static NotificationEvent matchSucceeded(long matchId, Instant at) {
		var event = new NotificationEvent();
		event.eventKey = MATCH_SUCCEEDED + ":" + matchId;
		event.type = MATCH_SUCCEEDED;
		event.referenceType = "MATCH_REQUEST";
		event.referenceId = matchId;
		event.createdAt = at;
		event.processedAt = at;
		return event;
	}

	public long getId() {
		return id;
	}
}
