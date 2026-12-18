package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class MyGroupResponse {

	private MyGroupResponse() {
	}

	@Schema(name = "MyGroupsResponse")
	public record Groups(
			@Schema(description = "현재 선택 그룹 ID. 활성 소속이 없으면 null", requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
			Long selectedGroupId,
			@Schema(description = "본인이 소속된 활성 그룹 목록", requiredMode = Schema.RequiredMode.REQUIRED)
			List<Item> groups) {
	}

	@Schema(name = "MyGroupItemResponse")
	public record Item(
			@Schema(description = "그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) long groupId,
			@Schema(description = "그룹명", requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(description = "그룹 사진 키", requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String profileImageKey,
			@Schema(description = "가입 시각", requiredMode = Schema.RequiredMode.REQUIRED) Instant joinedAt,
			@Schema(description = "현재 선택한 그룹인지 여부", requiredMode = Schema.RequiredMode.REQUIRED) boolean isSelected,
			@Schema(description = "현재 활성 그룹원 수", requiredMode = Schema.RequiredMode.REQUIRED) long memberCount) {
	}

	@Schema(name = "SelectedGroupResponse")
	public record Selected(@Schema(description = "저장한 현재 그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) long selectedGroupId) {
	}
}
