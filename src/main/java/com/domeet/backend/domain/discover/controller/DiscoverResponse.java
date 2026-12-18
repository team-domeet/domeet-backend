package com.domeet.backend.domain.discover.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class DiscoverResponse {
	private DiscoverResponse() {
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
