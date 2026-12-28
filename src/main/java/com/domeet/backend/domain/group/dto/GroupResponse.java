package com.domeet.backend.domain.group.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class GroupResponse {

	@Schema(name = "GroupMemberPublicProfilesResponse")
	public record PublicProfiles(@Schema(description = "현재 그룹 구성원의 공개 프로필") List<PublicProfile> members) {
	}

	@Schema(name = "GroupMemberPublicProfileResponse")
	public record PublicProfile(
			@Schema(description = "닉네임") String nickname,
			@Schema(description = "프로필 사진 키") String profileImageKey,
			@Schema(description = "자기소개", nullable = true) String bio,
			@Schema(description = "관심사") List<Interest> interests,
			@Schema(description = "공개한 경우 한국 시간 기준 연 나이. 출생 연도 미확보 시 생략")
			@JsonInclude(JsonInclude.Include.NON_NULL) Integer age,
			@Schema(description = "공개한 경우에만 표시", allowableValues = {"MALE", "FEMALE"})
			@JsonInclude(JsonInclude.Include.NON_NULL) String gender,
			@Schema(description = "조회한 그룹의 정식 그룹장 여부", requiredMode = Schema.RequiredMode.REQUIRED)
			@com.fasterxml.jackson.annotation.JsonProperty("isLeader") boolean isLeader) {
	}

	private GroupResponse() {
	}

	@Schema(name = "UploadedGroupPhotoResponse")
	public record UploadedPhoto(@Schema(description = "그룹 생성·수정에 사용할 본인 소유 사진 키") String profileImageKey) {
	}

	@Schema(name = "CreatedGroupResponse")
	public record Created(
			@Schema(description = "생성된 그룹 ID") long id,
			@Schema(description = "최초 생성 시각. 재시도에도 같은 값") Instant createdAt) {
	}

	@Schema(name = "GroupDetailResponse")
	public record Detail(
			@Schema(description = "그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) long id,
			@Schema(description = "그룹명", requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(description = "그룹 사진 키", requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String profileImageKey,
			@Schema(description = "그룹 소개", requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String description,
			@Schema(description = "그룹 지역", requiredMode = Schema.RequiredMode.REQUIRED) Region region,
			@Schema(description = "관심사", requiredMode = Schema.RequiredMode.REQUIRED) List<Interest> interests,
			@Schema(description = "활성 그룹 멤버", requiredMode = Schema.RequiredMode.REQUIRED) List<Member> members,
			@Schema(description = "응답 멤버 수", requiredMode = Schema.RequiredMode.REQUIRED) int memberCount,
			@Schema(description = "현재 로그인 사용자의 관심 등록 여부", requiredMode = Schema.RequiredMode.REQUIRED) boolean isFavorite) {
	}

	@Schema(name = "GroupRegionResponse")
	public record Region(
			@Schema(description = "지역 코드", requiredMode = Schema.RequiredMode.REQUIRED) String code,
			@Schema(description = "지역명", requiredMode = Schema.RequiredMode.REQUIRED) String name) {
	}

	@Schema(name = "GroupInterestResponse")
	public record Interest(
			@Schema(description = "관심사 ID", requiredMode = Schema.RequiredMode.REQUIRED) short id,
			@Schema(description = "관심사명", requiredMode = Schema.RequiredMode.REQUIRED) String name) {
	}

	@Schema(name = "GroupMemberDetailResponse")
	public record Member(
			@Schema(description = "공개 닉네임", requiredMode = Schema.RequiredMode.REQUIRED) String nickname,
			@Schema(description = "프로필 사진 키", requiredMode = Schema.RequiredMode.REQUIRED) String profileImageKey) {
	}

	@Schema(name = "GroupCardPageResponse")
	public record Page(
			@Schema(description = "홈 그룹 카드") List<Card> groups,
			@Schema(description = "다음 페이지 커서", nullable = true) String nextCursor) {
	}

	@Schema(name = "GroupCardResponse")
	public record Card(
			@Schema(description = "그룹 ID") long id,
			@Schema(description = "그룹명") String name,
			@Schema(description = "그룹 사진 키", nullable = true) String profileImageKey,
			@Schema(description = "지역") Region region,
			@Schema(description = "활성 멤버 수") int memberCount,
			@Schema(description = "관심사") List<Interest> interests,
			@Schema(description = "그룹 소개", nullable = true) String description,
			@Schema(description = "활성 멤버 평균 연 나이 소수점 버림. 계산 불가 시 null", nullable = true) Integer averageAge,
			@Schema(description = "가입 순서 기준 멤버 사진 키 최대 3개") List<String> memberProfileImageKeys) {
	}
}
