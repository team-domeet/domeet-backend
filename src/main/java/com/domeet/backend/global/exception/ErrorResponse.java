package com.domeet.backend.global.exception;

import io.swagger.v3.oas.annotations.media.Schema;

public record ErrorResponse(
		@Schema(description = "클라이언트가 분기하는 고정 오류 코드", example = "SIGNUP_STATE_CONFLICT",
				requiredMode = Schema.RequiredMode.REQUIRED)
		String code,
		@Schema(description = "사용자에게 안내할 고정 오류 메시지", example = "현재 가입 단계에서 처리할 수 없습니다.",
				requiredMode = Schema.RequiredMode.REQUIRED)
		String message
) {

	public static ErrorResponse from(ErrorCode errorCode) {
		return new ErrorResponse(errorCode.name(), errorCode.getMessage());
	}
}
