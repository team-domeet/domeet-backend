package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.repository.SocialLoginAttemptRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SocialLoginAttemptCleanupService {
	private static final int BATCH_SIZE = 500;
	private final SocialLoginAttemptRepository attempts;
	private final DatabaseClock clock;

	public SocialLoginAttemptCleanupService(SocialLoginAttemptRepository attempts, DatabaseClock clock) {
		this.attempts = attempts;
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public int deleteExpiredAttempts() {
		return attempts.deleteExpiredBatch(clock.statementTime(), BATCH_SIZE);
	}
}
