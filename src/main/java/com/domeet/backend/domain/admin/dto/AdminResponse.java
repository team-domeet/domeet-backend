package com.domeet.backend.domain.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AdminResponse {
	private AdminResponse() {
	}

	@Schema(name = "TemporaryRestriction")
	public record Restriction(long id, Instant startsAt, Instant endsAt) {
	}

	@Schema(name = "MyTemporaryRestrictionStatus")
	public record RestrictionStatus(boolean restricted, Instant startsAt, Instant endsAt) {
	}

	@Schema(name = "FormalSanction")
	public record Sanction(long id, String type, String reason, Instant startsAt, Instant endsAt) {
	}

	@Schema(name = "AppealIdentityAttempt")
	public record IdentityAttempt(UUID verificationId, String storeId, String channelKey, Instant expiresAt) {
	}

	@Schema(name = "SanctionAppealReceipt")
	public record AppealReceipt(long appealId, String status) {
	}

	@Schema(name = "OwnSanctionAppeal")
	public record OwnAppeal(long id, long sanctionId, String status, Instant dueAt, String result,
			String decisionReason, Instant createdAt) {
	}

	@Schema(name = "AdminSanctionAppealPage")
	public record AppealPage(List<AppealReview> items, Long nextBeforeId) {
	}

	@Schema(name = "AdminSanctionAppeal")
	public record AppealReview(OwnAppeal appeal, String reason, Long reviewerAdminId, boolean hasAttachment) {
	}

	@Schema(name = "AdminOperatorSession")
	public record OperatorSession(long id, String role) {
	}

	@Schema(name = "AdminSanctionHistoryItem")
	public record SanctionHistoryItem(long id, String type, String reason, String status,
			Instant startsAt, Instant endsAt, Long reportId) {
	}

	@Schema(name = "AdminUserSanctions")
	public record UserSanctions(long userId, String accountStatus, Sanction activeRestriction, List<SanctionHistoryItem> history) {
	}

	@Schema(name = "AdminAppealDetail")
	public record AppealDetail(AppealReview review, long userId, long originalAdminId, Sanction sanction,
			String sanctionStatus, Long reportId, boolean extended) {
	}
}
