package com.domeet.backend.domain.report.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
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
	private final LoginSessionService sessions;

	public ReportService(ReportRepository reports, LoginSessionService sessions) {
		this.reports = reports;
		this.sessions = sessions;
	}

	@Transactional(readOnly = true)
	public String readOwnStatus(String authorization, long reportId) {
		long userId = sessions.requireActiveMember(authorization);
		return reports.findReporterStatus(reportId, userId)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_NOT_FOUND));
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
