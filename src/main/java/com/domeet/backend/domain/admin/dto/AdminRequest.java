package com.domeet.backend.domain.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class AdminRequest {
	@Schema(name = "AdminGroupDiscoveryVisibilityRequest")
	public record DiscoveryVisibility(@Schema(description = "홈 목록 및 검색 숨김 여부") @NotNull Boolean hidden) {
	}

	private AdminRequest() {
	}

	@Schema(name = "StartTemporaryRestriction")
	public record StartRestriction(@Min(1) @Max(7) int days, @NotBlank @Size(max = 1000) String reason) {
	}

	@Schema(name = "ReleaseTemporaryRestriction")
	public record ReleaseRestriction(@NotBlank @Size(max = 1000) String reason) {
	}

	public enum SanctionType { WARNING, SUSPEND_7D, SUSPEND_30D, PERMANENT }

	@Schema(name = "IssueFormalSanction")
	public record IssueSanction(@NotNull SanctionType type,
			@NotBlank @Size(max = 300) @Pattern(regexp = "[^\\x00]*")
			@Schema(description = "대상자에게 공개할 사유. 신고자 신원과 증거 내용 제외") String reason) {
	}

	@Schema(name = "ReleaseFormalSuspension")
	public record ReleaseSuspension(
			@NotBlank @Size(max = 300) @Pattern(regexp = "[^\\x00]*")
			@Schema(description = "대상자에게 공개할 해제 사유") String reason) {
	}

	@Schema(name = "SubmitSanctionAppeal")
	public record SubmitAppeal(@NotNull UUID verificationId,
			@NotBlank @Size(max = 1000) @Pattern(regexp = "[^\\x00]*") String reason) {
	}

	@Schema(name = "ExtendSanctionAppeal")
	public record ExtendAppeal(@Min(1) @Max(7) int days,
			@NotBlank @Size(max = 300) @Pattern(regexp = "[^\\x00]*") String reason) {
	}

	public enum AppealOutcome { UPHELD, REDUCED, RELEASED }

	@Schema(name = "ResolveSanctionAppeal")
	public record ResolveAppeal(@NotNull AppealOutcome outcome,
			@NotBlank @Size(max = 300) @Pattern(regexp = "[^\\x00]*") String reason) {
	}
}
