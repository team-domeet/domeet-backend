package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.matching.repository.MatchRequestRepository;
import com.domeet.backend.domain.matching.repository.MatchVoteEligibilityRepository;
import com.domeet.backend.domain.notification.service.NotificationService;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatchVoteReminderService {
	private static final Duration WINDOW = Duration.ofHours(3);
	private static final int BATCH_SIZE = 100;
	private final MatchRequestRepository requests;
	private final MatchVoteEligibilityRepository eligibilities;
	private final NotificationService notifications;
	private final DatabaseClock clock;

	public MatchVoteReminderService(MatchRequestRepository requests, MatchVoteEligibilityRepository eligibilities,
			NotificationService notifications, DatabaseClock clock) {
		this.requests = requests;
		this.eligibilities = eligibilities;
		this.notifications = notifications;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${domeet.matching.reminder.fixed-delay-ms:60000}",
			initialDelayString = "${domeet.matching.reminder.initial-delay-ms:60000}")
	@Transactional
	public int remindDueVotes() {
		var now = clock.statementTime();
		int processed = 0;
		for (var request : requests.lockDueVoteReminders(now, now.plus(WINDOW), BATCH_SIZE)) {
			var recipients = eligibilities.findPendingReminderRecipients(request.getId());
			var issuedAt = clock.statementTime();
			if (request.getExpiresAt().isAfter(issuedAt)
					&& notifications.recordVoteReminder(request.getId(), recipients, issuedAt)) {
				processed++;
			}
		}
		return processed;
	}
}
