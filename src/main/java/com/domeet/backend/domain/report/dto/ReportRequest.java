package com.domeet.backend.domain.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class ReportRequest {
	private ReportRequest() {
	}

	public enum ReportReason {
		ABUSE, SEXUAL_CONTENT, SPAM, IMPERSONATION, OTHER
	}

	@Schema(name = "ProfileReportRequest")
	public record ProfileReport(@NotNull ReportReason reason,
			@Size(max = 1000) @Pattern(regexp = "[^\\x00]*") String description) {
	}

	public enum RetentionBasis {
		LEGAL_OBLIGATION, ONGOING_DISPUTE
	}

	@Schema(name = "AdminEvidenceRetentionExtension")
	public record RetentionExtension(
			@NotNull @Schema(description = "보존 근거") RetentionBasis basis,
			@NotBlank @Size(max = 1000) @Schema(description = "연장 근거의 상세 설명") String reason,
			@NotNull @Schema(description = "새 만료 시각") Instant expiresAt) {
	}
}
