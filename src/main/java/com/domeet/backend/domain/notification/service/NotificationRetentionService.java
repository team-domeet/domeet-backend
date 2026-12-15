package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.notification.repository.InboxNotificationRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationRetentionService {
	private static final int BATCH_SIZE = 500;
	private final InboxNotificationRepository inbox;
	private final DatabaseClock clock;

	public NotificationRetentionService(InboxNotificationRepository inbox, DatabaseClock clock) {
		this.inbox = inbox;
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public int deleteExpiredNotifications() {
		return inbox.deleteExpiredBatch(clock.statementTime(), BATCH_SIZE);
	}
}
