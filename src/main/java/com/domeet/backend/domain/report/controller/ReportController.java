package com.domeet.backend.domain.report.controller;

import com.domeet.backend.domain.report.controller.docs.ReportApi;
import com.domeet.backend.domain.report.dto.ReportRequest;
import com.domeet.backend.domain.report.dto.ReportResponse;
import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.domain.report.service.AdminReportService;
import com.domeet.backend.domain.report.service.ReportService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReportController implements ReportApi {
	private final AdminReportService reports;
	private final ReportService memberReports;

	public ReportController(AdminReportService reports, ReportService memberReports) {
		this.reports = reports;
		this.memberReports = memberReports;
	}

	@Override
	public ResponseEntity<ReportResponse.Status> readOwnStatus(String authorization, long reportId) {
		String status = memberReports.readOwnStatus(authorization, reportId);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new ReportResponse.Status(reportId, status));
	}

	@Override
	public ResponseEntity<Void> startReview(String authorization, long reportId) {
		reports.startReview(authorization, reportId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> completeWithoutAction(String authorization, long reportId) {
		reports.completeWithoutAction(authorization, reportId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<ReportResponse.RetentionResult> extendEvidence(String authorization, long reportId,
			ReportRequest.RetentionExtension request) {
		int count = reports.extendEvidence(authorization, reportId, request.expiresAt(),
				request.basis().name() + ": " + request.reason().strip());
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new ReportResponse.RetentionResult(count));
	}

	@Override
	public ResponseEntity<ReportResponse.Page> list(String authorization, Long beforeId) {
		var page = reports.list(authorization, beforeId);
		var items = page.items().stream().map(this::summary).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ReportResponse.Page(items, page.nextBeforeId()));
	}

	@Override
	public ResponseEntity<ReportResponse.Detail> read(String authorization, long reportId) {
		var detail = reports.read(authorization, reportId);
		var evidence = detail.evidence().stream().map(item -> new ReportResponse.Evidence(
				item.getId(), item.getSequence(), item.getMessageId(), item.getSenderUserId(), item.getContent(),
				item.getSentAt(), item.getDeleted(), item.getReportedMessage(), item.getImageCount(), item.getExpiresAt())).toList();
		var report = detail.report();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ReportResponse.Detail(summary(report), report.getDescription(), evidence,
						report.getAssignedAdminId(), report.getResolution(), report.getResolvedAt()));
	}

	@Override
	public ResponseEntity<byte[]> readImage(String authorization, long reportId, long evidenceId, short position) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
				.body(reports.readImage(authorization, reportId, evidenceId, position));
	}

	private ReportResponse.Summary summary(ReportRepository.ReportSummary row) {
		return new ReportResponse.Summary(row.getId(), row.getTargetType(), row.getTargetId(), row.getReason(),
				row.getStatus(), row.getCreatedAt(), row.getExpiresAt());
	}
}
