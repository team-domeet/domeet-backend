package com.domeet.backend.domain.auth.controller.docs;

import com.domeet.backend.domain.auth.dto.SignupRequiredResponse;
import com.domeet.backend.domain.auth.dto.SocialLoginRequest;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@Tag(name = "소셜 로그인")
@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류. 내부 원인은 응답에 포함하지 않음",
		content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
				schema = @Schema(implementation = ErrorResponse.class),
				examples = @ExampleObject(value = "{\"code\":\"INTERNAL_SERVER_ERROR\",\"message\":\"서버 내부 오류입니다.\"}")))
public interface AuthApi {

	@Operation(operationId = "socialLogin", summary = "소셜 로그인 및 가입 진입",
			description = "현재 Google 미연결 계정에 가입 토큰을 발급합니다. 기존 회원의 세션 발급과 카카오·Apple은 후속 구현 범위입니다.")
	@ApiResponse(responseCode = "200", description = "미연결 Google 계정의 가입 진입",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = SignupRequiredResponse.class)))
	@ApiResponse(responseCode = "400", description = "요청 형식 또는 필수 입력값 오류",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"HTTP_400\",\"message\":\"요청을 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 Google ID 토큰",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SOCIAL_TOKEN\",\"message\":\"소셜 인증 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "501", description = "미지원 제공자 또는 이미 연결된 회원",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SOCIAL_LOGIN_NOT_IMPLEMENTED\",\"message\":\"아직 지원하지 않는 로그인 경로입니다.\"}")))
	@ApiResponse(responseCode = "503", description = "인증 설정·토큰 검증·저장소 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SOCIAL_LOGIN_UNAVAILABLE\",\"message\":\"소셜 로그인을 사용할 수 없습니다.\"}")))
	@PostMapping(path = "/api/v1/auth/social-logins", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<SignupRequiredResponse> login(@Valid @RequestBody SocialLoginRequest request);
}
