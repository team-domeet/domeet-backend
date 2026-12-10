package com.domeet.backend.domain.report.service;

import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {
	private final ReportRepository reports;

	public ReportService(ReportRepository reports) {
		this.reports = reports;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public long submitMessageReport(long userId, long roomId, long messageId, Instant joinedAt, Instant sentAt,
			String reason, String description, Instant at) {
		long id = reports.insertMessageReport(userId, messageId, reason, description, at)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_ALREADY_RECEIVED));
		reports.captureMessageEvidence(id, roomId, messageId, joinedAt, sentAt, at);
		return id;
	}
}
