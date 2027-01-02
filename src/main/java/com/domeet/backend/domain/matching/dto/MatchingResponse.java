package com.domeet.backend.domain.matching.dto;

import com.domeet.backend.domain.matching.enums.MatchPairStatus;
import com.domeet.backend.domain.matching.enums.MatchRequestStatus;
import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class MatchingResponse {
	private MatchingResponse() {
	}

	@Schema(name = "MyActiveMatchVotesResponse")
	public record ActiveVotes(@Schema(description = "미투표 우선, 마감 임박순의 진행 중 투표") List<ActiveVote> votes) {
	}

	@Schema(name = "MyActiveMatchVoteItem")
	public record ActiveVote(
			@Schema(description = "매칭 요청 ID") long matchRequestId,
			@Schema(description = "신청 그룹 ID") long requesterGroupId,
			@Schema(description = "신청 그룹명") String requesterGroupName,
			@Schema(description = "대상 그룹 ID") long targetGroupId,
			@Schema(description = "대상 그룹명") String targetGroupName,
			@Schema(description = "매칭 요청 상태") MatchRequestStatus status,
			@Schema(description = "본인의 유효 투표 제출 여부") boolean hasVoted,
			@Schema(description = "마감 시각") Instant expiresAt,
			@Schema(description = "서버 조회 시 남은 초") long remainingSeconds) {
	}

	@Schema(name = "MatchPairStatusResponse")
	public record PairStatus(
			@Schema(description = "현재 선택 그룹 ID. 선택하지 않았거나 유효하지 않으면 null", nullable = true,
					requiredMode = Schema.RequiredMode.REQUIRED) Long selectedGroupId,
			@Schema(description = "선택 그룹과 대상 그룹의 매칭 상태. 선택 그룹 없음·대상과 같음·차단은 NONE",
					requiredMode = Schema.RequiredMode.REQUIRED) MatchPairStatus status,
			@Schema(description = "VOTING·MATCHED일 때 매칭 요청 ID", nullable = true,
					requiredMode = Schema.RequiredMode.REQUIRED) Long matchRequestId,
			@Schema(description = "COOLDOWN일 때 재신청 가능 시각", nullable = true,
					requiredMode = Schema.RequiredMode.REQUIRED) Instant reapplyAvailableAt) {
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
			@Schema(description = "현재 로그인 사용자의 투표 제출 및 변경 가능 여부", requiredMode = Schema.RequiredMode.REQUIRED) boolean canVote,
			@Schema(description = "DB 현재 시각 기준 투표 마감까지 남은 초. 종료 또는 마감 후 0", requiredMode = Schema.RequiredMode.REQUIRED) long remainingSeconds,
			@Schema(description = "그룹별 투표 합계", requiredMode = Schema.RequiredMode.REQUIRED) List<VoteGroupStatus> groups) {
	}

	@Schema(name = "MatchVoteGroupStatus")
	public record VoteGroupStatus(
			@Schema(description = "그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) long groupId,
			@Schema(description = "활성 그룹의 현재 이름. 해체 시 없음", nullable = true) String groupName,
			@Schema(description = "활성 그룹의 현재 소개", nullable = true) String groupDescription,
			@Schema(description = "현재 유효 투표자 수", requiredMode = Schema.RequiredMode.REQUIRED) long eligibleVoterCount,
			@Schema(description = "찬성 수", requiredMode = Schema.RequiredMode.REQUIRED) long approveCount,
			@Schema(description = "반대 수", requiredMode = Schema.RequiredMode.REQUIRED) long rejectCount,
			@Schema(description = "미투표 수", requiredMode = Schema.RequiredMode.REQUIRED) long pendingCount) {
	}

	@Schema(name = "MyMatchVotesResponse")
	public record VoteHistory(
			@Schema(description = "본인이 제출한 종료 투표 기록") List<VoteHistoryItem> votes,
			@Schema(description = "다음 페이지 cursor. 마지막 페이지는 null", nullable = true) String nextCursor) {
	}

	@Schema(name = "MyMatchVoteHistoryItem")
	public record VoteHistoryItem(
			@Schema(description = "매칭 요청 ID") long matchRequestId,
			@Schema(description = "본인 그룹 ID") long myGroupId,
			@Schema(description = "본인 그룹명") String myGroupName,
			@Schema(description = "상대 그룹 ID") long targetGroupId,
			@Schema(description = "상대 그룹명") String targetGroupName,
			@Schema(description = "본인의 최종 선택") MatchVoteChoice myChoice,
			@Schema(description = "최종 매칭 요청 상태") MatchRequestStatus status,
			@Schema(description = "실패 사유. 성공 상태에서는 null", nullable = true) String failureReason,
			@Schema(description = "투표 종료 시각") Instant voteEndedAt) {
	}
}
