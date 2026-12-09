package com.domeet.backend.domain.discover.controller;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class DiscoverResponse {
	private DiscoverResponse() {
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
