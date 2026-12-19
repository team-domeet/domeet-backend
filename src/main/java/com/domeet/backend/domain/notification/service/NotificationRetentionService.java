package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.notification.repository.InboxNotificationRepository;
import com.domeet.backend.domain.notification.repository.NotificationEventRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.temporal.ChronoUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationRetentionService {
	private static final int BATCH_SIZE = 500;
	private final InboxNotificationRepository inbox;
	private final DatabaseClock clock;
	private final NotificationEventRepository events;

	public NotificationRetentionService(InboxNotificationRepository inbox, DatabaseClock clock, NotificationEventRepository events) {
		this.inbox = inbox;
		this.clock = clock;
		this.events = events;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public int deleteExpiredNotifications() {
		var now = clock.statementTime();
		int deleted = inbox.deleteExpiredBatch(now, BATCH_SIZE);
		// Message events are never replayed after the original message has been stored.
		events.deleteExpiredMessageEvents(now.minus(30, ChronoUnit.DAYS), BATCH_SIZE);
		return deleted;
	}
}
