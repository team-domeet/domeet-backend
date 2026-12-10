package com.domeet.backend.domain.report.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminReportService {
	private static final int PAGE_SIZE = 20;
	private final LoginSessionService sessions;
	private final ReportRepository reports;

	public AdminReportService(LoginSessionService sessions, ReportRepository reports) {
		this.sessions = sessions;
		this.reports = reports;
	}

	@Transactional
	public ReportPage list(String authorization, Long beforeId) {
		requireAdmin(authorization);
		var rows = reports.listAdminReports(beforeId == null ? Long.MAX_VALUE : beforeId, PAGE_SIZE + 1);
		if (rows.size() <= PAGE_SIZE) {
			return new ReportPage(rows, null);
		}
		return new ReportPage(rows.subList(0, PAGE_SIZE), rows.get(PAGE_SIZE - 1).getId());
	}

	@Transactional
	public ReportDetail read(String authorization, long reportId) {
		long adminId = requireAdmin(authorization);
		var report = reports.findAdminReport(reportId).orElseThrow(() -> new CustomException(ErrorCode.REPORT_NOT_FOUND));
		var evidence = reports.findMessageEvidence(reportId);
		reports.auditReportRead(adminId, "VIEW_REPORT", reportId, null, null);
		return new ReportDetail(report, evidence);
	}

	@Transactional
	public byte[] readImage(String authorization, long reportId, long evidenceId, short position) {
		long adminId = requireAdmin(authorization);
		byte[] image = reports.findEvidenceImage(reportId, evidenceId, position)
				.orElseThrow(() -> new CustomException(ErrorCode.REPORT_EVIDENCE_NOT_FOUND));
		reports.auditReportRead(adminId, "VIEW_EVIDENCE_IMAGE", reportId, evidenceId, position);
		return image;
	}

	private long requireAdmin(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return reports.lockActiveAdmin(userId).orElseThrow(() -> new CustomException(ErrorCode.ADMIN_ACCESS_FORBIDDEN));
	}

	public record ReportPage(List<ReportRepository.ReportSummary> items, Long nextBeforeId) {
	}

	public record ReportDetail(ReportRepository.ReportDetail report, List<ReportRepository.MessageEvidence> evidence) {
	}
}
