package com.domeet.backend.domain.auth.dto;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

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

	@Schema(name = "SignupTermsRequest")
	public record Consent(
			@Schema(description = "필수 약관 두 종류를 각각 한 번 제출",
					example = "[{\"id\":\"service\",\"version\":\"draft-1\"},{\"id\":\"privacy\",\"version\":\"draft-1\"}]")
			@NotNull @Size(min = 2, max = 2) List<@NotNull @Valid Item> consents
	) {
	}

	@Schema(name = "Consent")
	public record Item(
			@Schema(description = "필수 약관 ID", example = "service") @NotBlank String id,
			@Schema(description = "개발용 초안 약관 버전", example = "draft-1") @NotBlank String version
	) {
	}
}
