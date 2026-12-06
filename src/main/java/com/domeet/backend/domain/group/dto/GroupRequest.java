package com.domeet.backend.domain.group.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public final class GroupRequest {

	private GroupRequest() {
	}

	@Schema(name = "CreateGroupRequest")
	public record Create(
			@NotNull @Schema(description = "앞뒤 공백 제거 후 2~20 코드 포인트인 그룹명", example = "우리 그룹") String name,
			@Schema(description = "200 코드 포인트 이내 소개") String description,
			@Schema(description = "현재 회원이 사용할 수 있는 사진 키. 사진 없음은 null") String profileImageKey,
			@NotNull @Schema(description = "활성 동 단위 지역 코드") String regionCode,
			@NotNull @Schema(description = "서로 다른 활성 관심사 ID 1~5개") List<Short> interestIds) {
	}
}
