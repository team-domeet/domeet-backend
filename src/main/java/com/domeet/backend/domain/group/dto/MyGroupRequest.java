package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public final class MyGroupRequest {

	private MyGroupRequest() {
	}

	@Schema(name = "SelectedGroupRequest")
	public record Select(
			@Positive @NotNull @Schema(description = "본인이 가입한 활성 그룹 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long groupId) {
	}
}
