package com.domeet.backend.domain.discover.controller;

import com.domeet.backend.domain.group.enums.GroupGenderFilter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public final class DiscoverRequest {
	private DiscoverRequest() {
	}

	@Schema(name = "DiscoverFilterRequest")
	public record Filter(
			@NotNull @Schema(description = "그룹 성별 구성 조건") GroupGenderFilter gender,
			@Schema(description = "최소 평균 연 나이, 전체 연령은 null", nullable = true) Short minAge,
			@Schema(description = "최대 평균 연 나이, 60은 상한 없음", nullable = true) Short maxAge,
			@NotNull @Schema(description = "선택 지역 코드, 전체는 빈 배열") List<String> regionCodes,
			@NotNull @Schema(description = "하나 이상 일치할 관심사 ID, 전체는 빈 배열") List<Short> interestIds) {
	}
}
