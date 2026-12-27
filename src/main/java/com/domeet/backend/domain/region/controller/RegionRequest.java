package com.domeet.backend.domain.region.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public final class RegionRequest {
	private RegionRequest() {
	}

	@Schema(name = "RegionPointRequest")
	public record Point(
			@Schema(description = "WGS84 경도", example = "126.92379") @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
			@Schema(description = "WGS84 위도", example = "37.55491") @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude) {
	}
}
