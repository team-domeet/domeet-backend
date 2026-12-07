package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public final class GroupInvitationResponse {

	private GroupInvitationResponse() {
	}

	@Schema(name = "GroupInvitationIssueResponse")
	public record Issued(
			@Schema(description = "일회용 초대 토큰", requiredMode = Schema.RequiredMode.REQUIRED) String token,
			@Schema(description = "초대 만료 시각", requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt) {
		@Override
		public String toString() {
			return "Issued[token=<redacted>, expiresAt=" + expiresAt + "]";
		}
	}

	@Schema(name = "GroupInvitationPreviewResponse")
	public record Preview(
			@Schema(description = "그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) long groupId,
			@Schema(description = "그룹명", requiredMode = Schema.RequiredMode.REQUIRED) String groupName,
			@Schema(description = "그룹 사진 키", requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String profileImageKey,
			@Schema(description = "현재 활성 인원", requiredMode = Schema.RequiredMode.REQUIRED) int memberCount,
			@Schema(description = "초대 만료 시각", requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt) {
	}

	@Schema(name = "GroupInvitationAcceptedResponse")
	public record Accepted(
			@Schema(description = "가입한 그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) long groupId,
			@Schema(description = "가입 시각", requiredMode = Schema.RequiredMode.REQUIRED) Instant joinedAt) {
	}
}
