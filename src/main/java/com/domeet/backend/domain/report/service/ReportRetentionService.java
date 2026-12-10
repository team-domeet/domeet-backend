package com.domeet.backend.domain.report.service;

import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportRetentionService {
	private static final int BATCH_SIZE = 500;
	private final ReportRepository reports;
	private final DatabaseClock clock;

	public ReportRetentionService(ReportRepository reports, DatabaseClock clock) {
		this.reports = reports;
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public void removeExpiredRecords() {
		var now = clock.statementTime();
		reports.deleteExpiredEvidence(now, BATCH_SIZE);
		reports.deleteExpiredReportsWithoutEvidence(now, BATCH_SIZE);
	}
}
