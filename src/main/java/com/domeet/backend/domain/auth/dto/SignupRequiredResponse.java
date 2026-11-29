package com.domeet.backend.domain.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record SignupRequiredResponse(
		@Schema(description = "가입 진입 결과", allowableValues = "SIGNUP_REQUIRED", requiredMode = Schema.RequiredMode.REQUIRED)
		String result,
		@Schema(description = "후속 가입 API에 Bearer로 전달할 15분 유효 가입 토큰", requiredMode = Schema.RequiredMode.REQUIRED)
		String signupToken,
		@Schema(description = "다음 가입 단계", allowableValues = "TERMS", requiredMode = Schema.RequiredMode.REQUIRED)
		String nextStep
) {

	public SignupRequiredResponse(String signupToken) {
		this("SIGNUP_REQUIRED", signupToken, "TERMS");
	}

	@Override
	public String toString() {
		return "SignupRequiredResponse[result=" + result + ", nextStep=" + nextStep + "]";
	}
}
