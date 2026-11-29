package com.domeet.backend.domain.auth.controller.docs;

import com.domeet.backend.domain.auth.dto.SignupTermsRequest;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

@Tag(name = "가입 약관")
@SecurityRequirement(name = "signupBearer")
@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류. 내부 원인은 응답에 포함하지 않음",
		content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
				schema = @Schema(implementation = ErrorResponse.class),
				examples = @ExampleObject(value = "{\"code\":\"INTERNAL_SERVER_ERROR\",\"message\":\"서버 내부 오류입니다.\"}")))
public interface SignupTermsApi {

	@Operation(operationId = "consentToSignupTerms", summary = "필수 약관 동의",
			description = "개발용 초안입니다. DOMEET_DRAFT_TERMS_ENABLED=true에서 service·privacy의 draft-1에 동의합니다.")
	@ApiResponse(responseCode = "200", description = "약관 동의 완료",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(type = "object"),
					examples = @ExampleObject(value = "{\"nextStep\":\"IDENTITY_VERIFICATION\"}")))
	@ApiResponse(responseCode = "400", description = "요청 형식 오류 또는 필수 약관 목록·버전 불일치",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = {
						@ExampleObject(name = "약관 불일치", value = "{\"code\":\"INVALID_TERMS_CONSENTS\",\"message\":\"필수 약관 목록 또는 버전이 일치하지 않습니다.\"}"),
						@ExampleObject(name = "입력 형식 오류", value = "{\"code\":\"HTTP_400\",\"message\":\"요청을 처리할 수 없습니다.\"}")
					}))
	@ApiResponse(responseCode = "401", description = "가입 토큰 누락 또는 검증 실패",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "409", description = "회원 상태 또는 가입 단계 충돌",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SIGNUP_STATE_CONFLICT\",\"message\":\"현재 가입 단계에서 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "503", description = "초안 동의 비활성화 또는 저장소·토큰 검증 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SIGNUP_TERMS_UNAVAILABLE\",\"message\":\"약관 동의를 처리할 수 없습니다.\"}")))
	@PostMapping(path = "/api/v1/auth/signup/terms-consents", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Map<String, String>> consent(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody SignupTermsRequest request);
}
