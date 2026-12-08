package com.domeet.backend.domain.matching.dto;

import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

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

	@Schema(name = "MatchVoteStatusResponse")
	public record VoteStatus(
			@Schema(description = "매칭 요청 ID", requiredMode = Schema.RequiredMode.REQUIRED) long matchRequestId,
			@Schema(description = "매칭 요청 상태", requiredMode = Schema.RequiredMode.REQUIRED) MatchRequestStatus status,
			@Schema(description = "현재 로그인 사용자의 유효한 선택. 미투표 또는 자격 무효 시 null", nullable = true,
					requiredMode = Schema.RequiredMode.REQUIRED) MatchVoteChoice myChoice,
			@Schema(description = "DB 현재 시각 기준 투표 마감까지 남은 초. 종료 또는 마감 후 0", requiredMode = Schema.RequiredMode.REQUIRED) long remainingSeconds,
			@Schema(description = "그룹별 투표 합계", requiredMode = Schema.RequiredMode.REQUIRED) List<VoteGroupStatus> groups) {
	}

	@Schema(name = "MatchVoteGroupStatus")
	public record VoteGroupStatus(
			@Schema(description = "그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) long groupId,
			@Schema(description = "현재 유효 투표자 수", requiredMode = Schema.RequiredMode.REQUIRED) long eligibleVoterCount,
			@Schema(description = "찬성 수", requiredMode = Schema.RequiredMode.REQUIRED) long approveCount,
			@Schema(description = "반대 수", requiredMode = Schema.RequiredMode.REQUIRED) long rejectCount,
			@Schema(description = "미투표 수", requiredMode = Schema.RequiredMode.REQUIRED) long pendingCount) {
	}
}
