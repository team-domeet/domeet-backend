package com.domeet.backend.domain.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AdminRequest {
	private AdminRequest() {
	}

	@Schema(name = "StartTemporaryRestriction")
	public record StartRestriction(@Min(1) @Max(7) int days, @NotBlank @Size(max = 1000) String reason) {
	}

	@Schema(name = "ReleaseTemporaryRestriction")
	public record ReleaseRestriction(@NotBlank @Size(max = 1000) String reason) {
	}
}
