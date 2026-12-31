package com.domeet.backend.domain.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public final class WebWithdrawalResponse {
	private WebWithdrawalResponse() {
	}

	public record Start(
			@Schema(description = "포트원 상점 ID") String storeId,
			@Schema(description = "운영 본인인증 채널 키") String channelKey,
			@Schema(description = "웹 탈퇴용 인증 ID") UUID identityVerificationId,
			@Schema(description = "본인확인 요청용 일회용 값") UUID token) {
	}

	public record Verified(@Schema(description = "최종 탈퇴 확인용 일회용 값") UUID token) {
	}
}
