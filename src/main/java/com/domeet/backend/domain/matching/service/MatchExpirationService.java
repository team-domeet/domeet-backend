package com.domeet.backend.domain.matching.service;

import com.domeet.backend.domain.matching.repository.MatchRequestRepository;
import com.domeet.backend.domain.matching.repository.MatchVoteGroupRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatchExpirationService {
	private static final int BATCH_SIZE = 100;

	private final MatchRequestRepository requests;
	private final MatchVoteGroupRepository voteGroups;
	private final DatabaseClock clock;

	public MatchExpirationService(MatchRequestRepository requests, MatchVoteGroupRepository voteGroups,
			DatabaseClock clock) {
		this.requests = requests;
		this.voteGroups = voteGroups;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${domeet.matching.expiration.fixed-delay-ms:60000}",
			initialDelayString = "${domeet.matching.expiration.initial-delay-ms:60000}")
	@Transactional
	public int expireDueRequests() {
		Instant now = clock.statementTime();
		var dueRequests = requests.lockExpiredVotingRequests(now, BATCH_SIZE);
		for (var request : dueRequests) {
			request.failExpired(now);
			voteGroups.findAllByMatchRequestId(request.getId()).forEach(group -> group.fail());
		}
		return dueRequests.size();
	}
}
