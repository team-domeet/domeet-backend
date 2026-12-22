package com.domeet.backend.domain.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.domeet.backend.domain.auth.enums.SocialProvider;

public final class AuthResponse {

	private AuthResponse() {
	}

	@Schema(name = "LinkedSocialAccountsResponse")
	public record LinkedSocialAccounts(List<SocialProvider> providers) {
	}

	@Schema(name = "SocialLoginAttemptResponse")
	public record LoginAttempt(
			@Schema(description = "로그인 시도 ID") UUID attemptId,
			@Schema(description = "제공자에 제출할 일회용 nonce") String nonce,
			@Schema(description = "발급 후 유효 시간(초)", example = "300") int expiresIn) {
		@Override
		public String toString() {
			return "LoginAttempt[expiresIn=" + expiresIn + "]";
		}
	}

	@Schema(name = "SignupPhotoResponse")
	public record SignupPhoto(@Schema(description = "가입 사진 ID") UUID photoId) {
	}

	@Schema(name = "SignupProfileSavedResponse")
	public record ProfileSaved(@Schema(description = "다음 가입 단계", allowableValues = "INTERESTS") String nextStep) {
	}

	@Schema(name = "SignupCompletedResponse")
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record SignupCompleted(
			@Schema(description = "가입 완료 결과", allowableValues = "SIGNUP_COMPLETED") String result,
			@Schema(description = "최초 가입 완료 시 발급한 액세스 토큰") String accessToken,
			@Schema(description = "최초 가입 완료 시 발급한 리프레시 토큰") String refreshToken,
			@Schema(description = "액세스 토큰 유효기간(초)") Long accessTokenExpiresIn) {
		public SignupCompleted(String result) {
			this(result, null, null, null);
		}

		@Override
		public String toString() {
			return "SignupCompleted[result=" + result + "]";
		}
	}

	@Schema(name = "TokenRefreshResponse")
	public record RefreshedTokens(
			@Schema(description = "새 액세스 토큰") String accessToken,
			@Schema(description = "새 리프레시 토큰") String refreshToken,
			@Schema(description = "액세스 토큰 유효기간(초)", example = "1800") long accessTokenExpiresIn
	) {
		@Override
		public String toString() {
			return "RefreshedTokens[accessTokenExpiresIn=" + accessTokenExpiresIn + "]";
		}
	}

	public sealed interface LoginResult permits LoggedIn, SignupRequired {
		String result();
	}

	@Schema(name = "LoggedInResponse")
	public record LoggedIn(
			@Schema(description = "로그인 결과", allowableValues = "LOGGED_IN") String result,
			@Schema(description = "두밋 API 호출용 액세스 토큰") String accessToken,
			@Schema(description = "로그인 세션 갱신용 토큰") String refreshToken,
			@Schema(description = "액세스 토큰 유효기간(초)", example = "1800") long accessTokenExpiresIn
	) implements LoginResult {

		@Override
		public String toString() {
			return "LoggedIn[result=" + result + ", accessTokenExpiresIn=" + accessTokenExpiresIn + "]";
		}
	}

	@Schema(name = "SignupRequiredResponse")
	public record SignupRequired(
			@Schema(description = "가입 진입 결과", allowableValues = "SIGNUP_REQUIRED", requiredMode = Schema.RequiredMode.REQUIRED)
			String result,
			@Schema(description = "후속 가입 API에 Bearer로 전달할 15분 유효 가입 토큰", requiredMode = Schema.RequiredMode.REQUIRED)
			String signupToken,
			@Schema(description = "다음 가입 단계", allowableValues = {"TERMS", "IDENTITY_VERIFICATION", "PROFILE", "INTERESTS"}, requiredMode = Schema.RequiredMode.REQUIRED)
			String nextStep
	) implements LoginResult {

		public SignupRequired(String signupToken) {
			this("SIGNUP_REQUIRED", signupToken, "TERMS");
		}

		@Override
		public String toString() {
			return "SignupRequired[result=" + result + ", nextStep=" + nextStep + "]";
		}
	}

	@Schema(name = "IdentityVerificationStartResponse")
	public record IdentityVerificationStart(
			@Schema(description = "포트원 SDK에 전달할 본인인증 시도 ID", requiredMode = Schema.RequiredMode.REQUIRED)
			UUID identityVerificationId,
			@Schema(description = "포트원 상점 ID", requiredMode = Schema.RequiredMode.REQUIRED)
			String storeId,
			@Schema(description = "등록된 V2 본인인증 채널 키", requiredMode = Schema.RequiredMode.REQUIRED)
			String channelKey,
			@Schema(description = "시도 만료 시각. 최대 15분이며 가입 토큰 만료를 넘지 않음", requiredMode = Schema.RequiredMode.REQUIRED)
			Instant expiresAt
	) {
	}

	@Schema(name = "IdentityVerificationConfirmResponse")
	public record IdentityVerificationConfirm(
			@Schema(description = "본인인증 및 가입 자격 검증 통과. 회원은 PENDING 상태", allowableValues = "VERIFIED", requiredMode = Schema.RequiredMode.REQUIRED)
			String status,
			@Schema(description = "포트원 결과의 생년월일 제공 여부", requiredMode = Schema.RequiredMode.REQUIRED)
			boolean birthDateAvailable,
			@Schema(description = "포트원 결과의 CI 제공 여부", requiredMode = Schema.RequiredMode.REQUIRED)
			boolean ciAvailable,
			@Schema(description = "다음 가입 단계", allowableValues = "PROFILE")
			String nextStep
	) {
	}

	@Schema(name = "SignupTermsResponse")
	public record SignupProgress(
			@Schema(description = "다음 가입 단계", allowableValues = {"IDENTITY_VERIFICATION", "PROFILE", "INTERESTS"}, requiredMode = Schema.RequiredMode.REQUIRED)
			String nextStep
	) {
	}
}
