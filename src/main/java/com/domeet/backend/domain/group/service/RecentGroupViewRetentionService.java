package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.group.repository.GroupDiscoveryRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecentGroupViewRetentionService {
	private static final Duration RETENTION = Duration.ofDays(30);
	private static final int BATCH_SIZE = 500;
	private final GroupDiscoveryRepository discovery;
	private final DatabaseClock clock;

	public RecentGroupViewRetentionService(GroupDiscoveryRepository discovery, DatabaseClock clock) {
		this.discovery = discovery;
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public int deleteExpiredViews() {
		return discovery.deleteExpiredViews(clock.statementTime().minus(RETENTION), BATCH_SIZE);
	}
}
