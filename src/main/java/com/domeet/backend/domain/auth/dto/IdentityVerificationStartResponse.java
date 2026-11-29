package com.domeet.backend.domain.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

public record IdentityVerificationStartResponse(
		@Schema(description = "포트원 SDK에 전달할 본인인증 시도 ID", requiredMode = Schema.RequiredMode.REQUIRED)
		UUID identityVerificationId,
		@Schema(description = "포트원 테스트 상점 ID", requiredMode = Schema.RequiredMode.REQUIRED)
		String storeId,
		@Schema(description = "등록된 V2 본인인증 테스트 채널 키", requiredMode = Schema.RequiredMode.REQUIRED)
		String channelKey,
		@Schema(description = "시도 만료 시각. 최대 15분이며 가입 토큰 만료를 넘지 않음", requiredMode = Schema.RequiredMode.REQUIRED)
		Instant expiresAt
) {
}
