package com.domeet.backend.domain.terms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public final class TermsResponse {

	private TermsResponse() {
	}

	@Schema(name = "TermsCatalogResponse")
	public record Catalog(
			@Schema(description = "정식 약관 본문이 없는 개발 검증용 초안 여부", example = "true",
					requiredMode = Schema.RequiredMode.REQUIRED) boolean draft,
			@Schema(description = "가입에 필요한 약관 ID와 버전",
					requiredMode = Schema.RequiredMode.REQUIRED) List<Item> terms
	) {

	}

	@Schema(name = "TermsItemResponse")
	public record Item(
			@Schema(description = "약관 ID", example = "service", requiredMode = Schema.RequiredMode.REQUIRED) String id,
			@Schema(description = "약관 문서 버전", example = "draft-1", requiredMode = Schema.RequiredMode.REQUIRED) String version,
			@Schema(description = "가입 시 필수 동의 여부", example = "true", requiredMode = Schema.RequiredMode.REQUIRED) boolean required,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String body
	) {
	}
}
