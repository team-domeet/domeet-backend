package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class GroupDepartureResponse {
	private GroupDepartureResponse() {}

	@Schema(name = "GroupLeadershipDelegationResponse")
	public record DelegationCreated(long delegationId, Instant expiresAt) {}

	@Schema(name = "PendingGroupLeadershipDelegationsResponse")
	public record PendingDelegations(List<PendingDelegation> delegations) {}

	@Schema(name = "PendingGroupLeadershipDelegationResponse")
	public record PendingDelegation(long delegationId, long requesterUserId, Instant expiresAt) {}
}
