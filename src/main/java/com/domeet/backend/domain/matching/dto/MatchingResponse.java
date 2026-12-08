package com.domeet.backend.domain.matching.dto;

import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public final class MatchingResponse {
	private MatchingResponse() {
	}

	@Schema(name = "MatchRequestCreatedResponse")
	public record Created(
			@Schema(description = "생성된 매칭 요청 ID", requiredMode = Schema.RequiredMode.REQUIRED) long matchRequestId,
			@Schema(description = "현재 매칭 요청 상태", requiredMode = Schema.RequiredMode.REQUIRED) MatchRequestStatus status,
			@Schema(description = "양측 투표 시작 시각", requiredMode = Schema.RequiredMode.REQUIRED) Instant startedAt,
			@Schema(description = "양측 투표 마감 시각", requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt) {
	}

	@Schema(name = "MatchVoteRecordedResponse")
	public record VoteRecorded(
			@Schema(description = "최초 투표 저장 여부", requiredMode = Schema.RequiredMode.REQUIRED) boolean recorded) {
	}
}
