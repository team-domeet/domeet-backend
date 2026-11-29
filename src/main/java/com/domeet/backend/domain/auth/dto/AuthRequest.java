package com.domeet.backend.domain.auth.dto;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public final class AuthRequest {

	private AuthRequest() {
	}

	@Schema(name = "SocialLoginRequest")
	public record SocialLogin(
			@Schema(description = "현재 Google만 지원", example = "GOOGLE")
			@NotNull SocialProvider provider,
			@Schema(description = "소셜 제공자 ID 토큰. 실제 토큰을 예시에 저장하지 않음", example = "example-google-id-token")
			@NotBlank String idToken,
			@Schema(description = "후속 제공자 연동용 예약 필드. 현재 사용하지 않음")
			String authorizationCode
	) {

		@Override
		public String toString() {
			return "SocialLogin[provider=" + provider + "]";
		}
	}
}
