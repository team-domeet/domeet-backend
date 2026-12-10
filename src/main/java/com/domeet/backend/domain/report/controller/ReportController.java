package com.domeet.backend.domain.report.controller;

import com.domeet.backend.domain.report.controller.docs.ReportApi;
import com.domeet.backend.domain.report.dto.ReportResponse;
import com.domeet.backend.domain.report.repository.ReportRepository;
import com.domeet.backend.domain.report.service.AdminReportService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReportController implements ReportApi {
	private final AdminReportService reports;

	public ReportController(AdminReportService reports) {
		this.reports = reports;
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
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ReportResponse.Detail(summary(detail.report()), detail.report().getDescription(), evidence));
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
