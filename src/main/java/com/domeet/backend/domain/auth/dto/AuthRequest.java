package com.domeet.backend.domain.auth.dto;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.hibernate.validator.constraints.CodePointLength;

public final class AuthRequest {

	private AuthRequest() {
	}

	@Schema(name = "SocialLinkAttemptRequest")
	public record LinkAttempt(@NotNull @Schema(allowableValues = {"GOOGLE", "KAKAO"}) SocialProvider provider) {
	}

	@Schema(name = "SocialLinkProofRequest")
	public record LinkProof(@NotNull SocialProvider provider, @NotNull UUID attemptId,
			@NotBlank @Size(max = 16000) String idToken) {
		@Override
		public String toString() {
			return "LinkProof[provider=" + provider + "]";
		}
	}

	@Schema(name = "SocialLinkReauthenticationRequest")
	public record LinkReauthentication(@NotNull @Valid LinkProof existing,
			@NotNull SocialProvider targetProvider) {
	}

	@Schema(name = "SocialLoginAttemptRequest")
	public record LoginAttempt(
			@NotNull @Schema(description = "로그인 제공자", allowableValues = {"KAKAO", "APPLE"}) SocialProvider provider) {
	}

	@Schema(name = "TokenRefreshRequest")
	public record Refresh(
			@Schema(description = "현재 로그인 세션의 리프레시 토큰")
			@NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String refreshToken
	) {
		@Override
		public String toString() {
			return "Refresh[redacted]";
		}
	}

	@Schema(name = "SocialLoginRequest")
	public record SocialLogin(
			@Schema(description = "Google 또는 카카오. Apple은 후속 지원", example = "GOOGLE")
			@NotNull SocialProvider provider,
			@Schema(description = "소셜 제공자 ID 토큰. 실제 토큰을 예시에 저장하지 않음", example = "example-google-id-token")
			@NotBlank String idToken,
			@Schema(description = "후속 제공자 연동용 예약 필드. 현재 사용하지 않음")
			String authorizationCode,
			@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
			@Schema(description = "카카오 로그인 시도 ID") UUID attemptId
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

	@Schema(name = "SignupProfileDraftRequest")
	public record ProfileDraft(
			@Schema(description = "가입 사진 업로드에서 발급한 ID") @NotNull UUID photoId,
			@Schema(description = "닉네임", minLength = 2, maxLength = 12) @NotBlank @CodePointLength(min = 2, max = 12) String nickname,
			@Schema(description = "사진 업로드 완료") @NotNull Gender gender,
			@Schema(description = "동 단위 거주 지역 코드") @NotBlank @Size(max = 20) String regionCode,
			@Schema(description = "자기소개") @Size(max = 150) String bio
	) {
	}

	public enum Gender {
		MALE, FEMALE
	}

	@Schema(name = "SignupCompletionRequest")
	public record CompleteSignup(
			@Schema(description = "등록된 관심사 ID 1~5개")
			@NotNull @Size(min = 1, max = 5) List<@NotNull @Positive Short> interestIds,
			@Schema(description = "최초 가입 완료 시 로그인 세션 발급 요청", defaultValue = "false") Boolean issueSession
	) {
	}

	@Schema(name = "Consent")
	public record Item(
			@Schema(description = "필수 약관 ID", example = "service") @NotBlank String id,
			@Schema(description = "약관 조회에서 받은 문서 버전", example = "draft-1") @NotBlank String version
	) {
	}
}
