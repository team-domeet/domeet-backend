package com.domeet.backend.domain.notification.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "notifications")
public class InboxNotification {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private long userId;
	private long eventId;
	private String type;
	private String title;
	private String body;
	private String targetType;
	private Long targetId;
	private Instant readAt;
	private Instant createdAt;
	private Instant expiresAt;

	protected InboxNotification() {
	}

	public static InboxNotification forMatch(long userId, long eventId, MatchNotificationType type,
			String targetType, Long targetId, Instant at) {
		var notification = new InboxNotification();
		notification.userId = userId;
		notification.eventId = eventId;
		notification.type = type.name();
		notification.title = type.title();
		notification.body = type.body();
		notification.targetType = targetType;
		notification.targetId = targetId;
		notification.createdAt = at;
		notification.expiresAt = at.plus(30, ChronoUnit.DAYS);
		return notification;
	}
}
