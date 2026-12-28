package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class GroupDepartureResponse {
	private GroupDepartureResponse() {}

	@Schema(name = "GroupManagementResponse")
	public record Management(
			@Schema(description = "정식 또는 임시 그룹장 관리 권한") boolean canManage,
			@com.fasterxml.jackson.annotation.JsonProperty("isLeader") @Schema(description = "정식 그룹장") boolean isLeader,
			@Schema(description = "현재 활성 멤버 수") long memberCount,
			@Schema(description = "정식 그룹장에게만 본인 외 활성 멤버 제공") List<Candidate> candidates) {}

	@Schema(name = "GroupDelegationCandidate")
	public record Candidate(@Schema(description = "위임 대상 ID") long userId,
			@Schema(description = "닉네임", nullable = true) String nickname) {}

	@Schema(name = "GroupLeadershipDelegationResponse")
	public record DelegationCreated(long delegationId, Instant expiresAt) {}

	@Schema(name = "PendingGroupLeadershipDelegationsResponse")
	public record PendingDelegations(List<PendingDelegation> delegations) {}

	@Schema(name = "PendingGroupLeadershipDelegationResponse")
	public record PendingDelegation(long delegationId, long requesterUserId, Instant expiresAt) {}
}
