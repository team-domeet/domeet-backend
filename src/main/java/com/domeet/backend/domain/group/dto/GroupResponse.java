package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public final class GroupResponse {

	private GroupResponse() {
	}

	@Schema(name = "CreatedGroupResponse")
	public record Created(
			@Schema(description = "생성된 그룹 ID") long id,
			@Schema(description = "최초 생성 시각. 재시도에도 같은 값") Instant createdAt) {
	}
}
