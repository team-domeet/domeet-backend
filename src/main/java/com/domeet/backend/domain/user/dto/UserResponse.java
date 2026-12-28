package com.domeet.backend.domain.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public final class UserResponse {

	@Schema(name = "MyProfileVisibilityResponse")
	public record Visibility(
			@Schema(description = "연 나이 공개 여부") boolean agePublic,
			@Schema(description = "성별 공개 여부") boolean genderPublic) {
	}

	@Schema(name = "UploadedMyProfilePhotoResponse")
	public record UploadedPhoto(@Schema(description = "프로필 저장에 사용할 사진 ID") java.util.UUID photoId) {
	}
	private UserResponse() {
	}

	@Schema(name = "ProfileOptionsResponse")
	public record ProfileOptions(
			@Schema(description = "활성 읍면동 목록") List<Region> regions,
			@Schema(description = "활성 관심사 목록") List<Interest> interests) {
	}

	@Schema(name = "MyProfileEditResponse")
	public record ProfileEdit(
			@Schema(description = "현재 프로필") Profile profile,
			@Schema(description = "현재 성별") String gender,
			@Schema(description = "본인확인 출생 연도", nullable = true, accessMode = Schema.AccessMode.READ_ONLY) Short birthYear) {
	}

	@Schema(name = "MyProfileResponse")
	public record Profile(
			@Schema(description = "닉네임") String nickname,
			@Schema(description = "프로필 사진 저장 키") String profileImageKey,
			@Schema(description = "자기소개", nullable = true) String bio,
			@Schema(description = "개인 지역") Region region,
			@Schema(description = "관심사 목록") List<Interest> interests) {
	}

	@Schema(name = "MyProfileRegion")
	public record Region(@Schema(description = "읍면동 코드") String code, @Schema(description = "읍면동 이름") String name) {
	}

	@Schema(name = "MyProfileInterest")
	public record Interest(@Schema(description = "관심사 ID") short id, @Schema(description = "관심사 이름") String name) {
	}

	@Schema(name = "BlockedUserListResponse")
	public record BlockedUsers(@Schema(description = "차단한 회원. 최근 차단 순") List<BlockedUser> users) {
	}

	@Schema(name = "BlockedUser")
	public record BlockedUser(
			@Schema(description = "차단한 회원 ID") long userId,
			@Schema(description = "닉네임. 탈퇴 등으로 이용할 수 없는 회원은 null", nullable = true) String nickname,
			@Schema(description = "차단 시각") java.time.Instant blockedAt) {
	}
}
