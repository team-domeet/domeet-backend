package com.domeet.backend.domain.report.dto;

import java.time.Instant;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

public final class ReportResponse {
	private ReportResponse() {
	}

	@Schema(name = "AdminReportPage")
	public record Page(List<Summary> items, @Schema(description = "다음 페이지의 beforeId") Long nextBeforeId) {
	}

	@Schema(name = "AdminReportSummary")
	public record Summary(long id, String targetType, long targetId, String reason, String status,
			Instant createdAt, Instant expiresAt) {
	}

	@Schema(name = "AdminReportDetail")
	public record Detail(Summary report, String description, List<Evidence> evidence, Long assignedAdminId,
			String resolution, Instant resolvedAt, List<ProfileEvidence> profileEvidence) {
	}

	@Schema(name = "ProfileReportReceipt")
	public record Receipt(long reportId, String status) {
	}

	@Schema(name = "AdminProfileEvidence")
	public record ProfileEvidence(long id, String type, JsonNode snapshot, boolean hasPhoto, Instant expiresAt) {
	}

	@Schema(name = "MyReportStatus")
	public record Status(long reportId,
			@Schema(allowableValues = {"RECEIVED", "REVIEWING", "COMPLETED"}) String status) {
	}

	@Schema(name = "AdminEvidenceRetentionResult")
	public record RetentionResult(int extendedEvidenceCount) {
	}

	@Schema(name = "AdminChatMessageEvidence")
	public record Evidence(long id, short sequence, long messageId, Long senderUserId, String content,
			Instant sentAt, boolean deleted, boolean target,
			@Schema(description = "1번부터 순서대로 조회할 증거 사진 수") int imageCount, Instant expiresAt) {
	}
}
