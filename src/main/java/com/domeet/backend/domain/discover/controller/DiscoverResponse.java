package com.domeet.backend.domain.discover.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import com.domeet.backend.domain.group.enums.GroupGenderFilter;
import java.time.Instant;
import java.util.List;

public final class DiscoverResponse {
	private DiscoverResponse() {
	}

	@Schema(name = "DiscoverFilterResponse")
	public record Filter(
			@Schema(description = "그룹 성별 구성 조건") GroupGenderFilter gender,
			@Schema(description = "최소 평균 연 나이", nullable = true) Short minAge,
			@Schema(description = "최대 평균 연 나이, 60은 상한 없음", nullable = true) Short maxAge,
			@Schema(description = "상위·하위 중복을 제거한 지역 코드") List<String> regionCodes,
			@Schema(description = "선택 관심사 ID") List<Short> interestIds) {
	}

	@Schema(name = "DiscoverFilterOptionsResponse")
	public record FilterOptions(List<FilterRegion> regions, List<FilterInterest> interests) {
	}

	public record FilterRegion(String code, String name, @Schema(nullable = true) String parentCode, String level) {
	}

	public record FilterInterest(Short id, String name) {
	}

	@Schema(name = "RecentGroupsResponse")
	public record RecentGroups(@Schema(description = "최근 조회순으로 정렬된 본인 기록 최대 30개") List<RecentGroup> groups) {
	}

	@Schema(name = "RecentGroupResponse")
	public record RecentGroup(
			@Schema(description = "그룹 ID") long groupId,
			@Schema(description = "그룹명") String name,
			@Schema(description = "그룹 사진 키", nullable = true) String profileImageKey,
			@Schema(description = "현재 그룹 지역") Region region,
			@Schema(description = "현재 활성 그룹원 수") int memberCount,
			@Schema(description = "마지막 조회 시각") Instant viewedAt) {
	}

	@Schema(name = "FavoriteGroupsResponse")
	public record FavoriteGroups(List<FavoriteGroup> groups, String nextCursor) {
	}

	@Schema(name = "FavoriteGroupResponse")
	public record FavoriteGroup(long groupId, String name, String profileImageKey, Region region, int memberCount,
			Instant favoritedAt) {
	}

	@Schema(name = "FavoriteGroupRegionResponse")
	public record Region(String code, String name) {
	}
}
