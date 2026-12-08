package com.domeet.backend.domain.matching.dto;

import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public final class MatchingRequest {
	private MatchingRequest() {
	}

	@Schema(name = "MatchVoteRequest")
	public record Vote(
			@NotNull @Schema(description = "투표 선택", requiredMode = Schema.RequiredMode.REQUIRED) MatchVoteChoice choice) {
	}
}
