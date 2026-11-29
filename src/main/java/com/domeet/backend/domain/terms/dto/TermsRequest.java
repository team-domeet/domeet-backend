package com.domeet.backend.domain.terms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class TermsRequest {

	private TermsRequest() {
	}

	@Schema(name = "SignupTermsRequest")
	public record Consent(
			@Schema(description = "필수 약관 두 종류를 각각 한 번 제출",
					example = "[{\"id\":\"service\",\"version\":\"draft-1\"},{\"id\":\"privacy\",\"version\":\"draft-1\"}]")
			@NotNull @Size(min = 2, max = 2) List<@NotNull @Valid Item> consents
	) {
	}

	@Schema(name = "Consent")
	public record Item(
			@Schema(description = "필수 약관 ID", example = "service") @NotBlank String id,
			@Schema(description = "개발용 초안 약관 버전", example = "draft-1") @NotBlank String version
	) {
	}
}
