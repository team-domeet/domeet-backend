package com.domeet.backend.auth.controller.docs;

import com.domeet.backend.auth.dto.SignupRequiredResponse;
import com.domeet.backend.auth.dto.SocialLoginRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@Tag(name = "소셜 로그인")
public interface AuthApi {

	@Operation(operationId = "socialLogin", summary = "소셜 로그인 및 가입 진입",
			description = "현재 Google 미연결 계정에 가입 토큰을 발급합니다. 기존 회원의 세션 발급과 카카오·Apple은 후속 구현 범위입니다.")
	@ApiResponse(responseCode = "200", description = "미연결 Google 계정의 가입 진입",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = SignupRequiredResponse.class)))
	@ApiResponse(responseCode = "400", description = "요청 형식 또는 필수 입력값 오류", content = @Content)
	@ApiResponse(responseCode = "401", description = "유효하지 않은 Google ID 토큰. 응답 본문 없음", content = @Content)
	@ApiResponse(responseCode = "501", description = "미지원 제공자 또는 이미 연결된 회원. 응답 본문 없음", content = @Content)
	@ApiResponse(responseCode = "503", description = "인증 설정·토큰 검증·저장소 사용 불가. 응답 본문 없음", content = @Content)
	@PostMapping(path = "/api/v1/auth/social-logins", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<SignupRequiredResponse> login(@Valid @RequestBody SocialLoginRequest request);
}
