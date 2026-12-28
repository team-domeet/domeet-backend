package com.domeet.backend.domain.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.hibernate.validator.constraints.CodePointLength;

public final class UserRequest {
	private UserRequest() {
	}

	@Schema(name = "UpdateProfileVisibilityRequest")
	public record Visibility(
			@Schema(description = "그룹 구성원 프로필에서 연 나이 공개") @NotNull Boolean agePublic,
			@Schema(description = "그룹 구성원 프로필에서 성별 공개") @NotNull Boolean genderPublic) {
	}

	@Schema(name = "UpdateMyProfileDetailsRequest")
	public record UpdateProfileDetails(
			@Schema(description = "닉네임", minLength = 2, maxLength = 12) @NotBlank @CodePointLength(min = 2, max = 12) String nickname,
			@Schema(description = "성별") @NotNull Gender gender,
			@Schema(description = "활성 읍면동 코드") @NotBlank @Size(max = 20) String regionCode,
			@Schema(description = "자기소개") @Size(max = 150) String bio,
			@Schema(description = "등록된 관심사 ID") @NotNull @Size(min = 1, max = 5) List<@NotNull @Positive Short> interestIds,
			@Schema(description = "교체할 본인 업로드 사진 ID. 생략하면 기존 사진 유지") UUID photoId) {
	}

	@Schema(name = "BlockUserRequest")
	public record Block(@Schema(description = "차단할 회원 ID") @NotNull @Positive Long targetUserId) {
	}

	public enum Gender {
		MALE, FEMALE
	}
}
