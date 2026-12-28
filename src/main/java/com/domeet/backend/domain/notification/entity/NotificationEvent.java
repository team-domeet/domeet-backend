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

	public static NotificationEvent forGroupChange(long matchId, long groupId, Instant at) {
		var event = forMatch(matchId, NotificationType.MATCH_GROUP_UPDATED, at);
		event.eventKey += ":" + groupId + ":" + at;
		return event;
	}

	public static NotificationEvent forMatch(long matchId, NotificationType type, Instant at) {
		return create(type, "MATCH_REQUEST", matchId, at);
	}

	public static NotificationEvent create(NotificationType type, String referenceType, long referenceId, Instant at) {
		var event = new NotificationEvent();
		event.eventKey = type.name() + ":" + referenceId;
		event.type = type.name();
		event.referenceType = referenceType;
		event.referenceId = referenceId;
		event.createdAt = at;
		event.processedAt = at;
		return event;
	}

	public String getEventKey() {
		return eventKey;
	}

	public long getId() {
		return id;
	}
}
