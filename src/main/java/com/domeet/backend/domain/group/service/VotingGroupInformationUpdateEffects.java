package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.matching.repository.MatchRequestRepository;
import com.domeet.backend.domain.matching.repository.MatchVoteEligibilityRepository;
import com.domeet.backend.domain.notification.service.NotificationService;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class VotingGroupInformationUpdateEffects implements GroupInformationUpdateEffects {
	private final MatchRequestRepository requests;
	private final MatchVoteEligibilityRepository eligibilities;
	private final NotificationService notifications;
	private final DatabaseClock clock;

	public VotingGroupInformationUpdateEffects(MatchRequestRepository requests, MatchVoteEligibilityRepository eligibilities,
			NotificationService notifications, DatabaseClock clock) {
		this.requests = requests;
		this.eligibilities = eligibilities;
		this.notifications = notifications;
		this.clock = clock;
	}

	@Override
	public void notifyActiveVoteParticipants(long groupId, Instant updatedAt) {
		for (var match : requests.lockVotingByGroupId(groupId, updatedAt)) {
			var recipients = eligibilities.findActiveResultRecipients(match.getId());
			var now = clock.statementTime();
			if (!recipients.isEmpty() && match.getExpiresAt().isAfter(now)) {
				notifications.recordGroupChange(match.getId(), groupId, recipients, updatedAt);
			}
		}
	}
}
