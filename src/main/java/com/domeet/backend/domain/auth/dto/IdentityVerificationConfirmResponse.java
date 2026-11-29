package com.domeet.backend.domain.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record IdentityVerificationConfirmResponse(
		@Schema(description = "테스트 본인인증 확인 결과. 가입 완료를 의미하지 않음", allowableValues = "VERIFIED", requiredMode = Schema.RequiredMode.REQUIRED)
		String status,
		@Schema(description = "포트원 결과의 생년월일 제공 여부", requiredMode = Schema.RequiredMode.REQUIRED)
		boolean birthDateAvailable,
		@Schema(description = "포트원 결과의 CI 제공 여부", requiredMode = Schema.RequiredMode.REQUIRED)
		boolean ciAvailable
) {
}
