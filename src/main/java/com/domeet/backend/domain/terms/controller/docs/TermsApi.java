package com.domeet.backend.domain.terms.controller.docs;

import com.domeet.backend.domain.terms.dto.TermsResponse;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Tag(name = "약관")
@RequestMapping("/api/v1/terms")
public interface TermsApi {

	@Operation(operationId = "getRequiredTerms", summary = "필수 초안 약관 목록 조회",
			description = "DOMEET_DRAFT_TERMS_ENABLED=true에서 가입 검증에 사용하는 ID·버전을 제공합니다. 정식 약관 본문은 제공하지 않습니다.")
	@ApiResponse(responseCode = "200", description = "필수 초안 약관 목록",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = TermsResponse.Catalog.class)))
	@ApiResponse(responseCode = "503", description = "개발용 초안 약관 비활성화",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = """
							{"code":"TERMS_UNAVAILABLE","message":"약관 정보를 사용할 수 없습니다."}
							""")))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping
	ResponseEntity<TermsResponse.Catalog> getRequiredTerms();
}
