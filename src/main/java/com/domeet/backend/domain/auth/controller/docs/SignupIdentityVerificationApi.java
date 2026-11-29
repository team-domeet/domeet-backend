package com.domeet.backend.domain.auth.controller.docs;

import com.domeet.backend.domain.auth.dto.IdentityVerificationConfirmResponse;
import com.domeet.backend.domain.auth.dto.IdentityVerificationStartResponse;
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
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@Tag(name = "가입 본인인증")
@SecurityRequirement(name = "signupBearer")
@RequestMapping("/api/v1/auth/signup/identity-verifications")
@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류. 내부 원인은 응답에 포함하지 않음",
		content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
				schema = @Schema(implementation = ErrorResponse.class),
				examples = @ExampleObject(value = "{\"code\":\"INTERNAL_SERVER_ERROR\",\"message\":\"서버 내부 오류입니다.\"}")))
public interface SignupIdentityVerificationApi {

	@Operation(operationId = "startSignupIdentityVerification", summary = "본인인증 테스트 시도 발급",
			description = "약관 동의를 마친 가입 중 회원에게 포트원 SDK 요청 정보를 발급합니다. 취소·실패 후 새 시도를 발급받습니다.")
	@ApiResponse(responseCode = "201", description = "본인인증 시도 발급",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = IdentityVerificationStartResponse.class)))
	@ApiResponse(responseCode = "401", description = "가입 토큰 누락 또는 검증 실패",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "409", description = "회원 상태 또는 가입 단계 충돌",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"SIGNUP_STATE_CONFLICT\",\"message\":\"현재 가입 단계에서 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "503", description = "포트원 테스트 채널·조회 또는 저장소 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"IDENTITY_VERIFICATION_UNAVAILABLE\",\"message\":\"본인인증을 처리할 수 없습니다.\"}")))
	@PostMapping
	ResponseEntity<IdentityVerificationStartResponse> start(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "confirmSignupIdentityVerification", summary = "본인인증 테스트 결과 확인",
			description = "서버가 포트원에 완료 여부를 조회합니다. 이미 확인한 시도는 저장된 결과를 반환하며 가입 완료 처리는 후속 범위입니다.")
	@ApiResponse(responseCode = "200", description = "본인인증 결과 확인",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = IdentityVerificationConfirmResponse.class)))
	@ApiResponse(responseCode = "400", description = "시도 ID가 UUID 형식이 아님",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"HTTP_400\",\"message\":\"요청을 처리할 수 없습니다.\"}")))
	@ApiResponse(responseCode = "401", description = "가입 토큰 누락 또는 검증 실패",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"INVALID_SIGNUP_TOKEN\",\"message\":\"가입 토큰이 유효하지 않습니다.\"}")))
	@ApiResponse(responseCode = "404", description = "현재 회원에게 유효한 시도가 없음",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND\",\"message\":\"본인인증 시도를 찾을 수 없습니다.\"}")))
	@ApiResponse(responseCode = "409", description = "시도 만료·가입 상태 충돌·포트원 인증 미완료",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = {
						@ExampleObject(name = "만료", value = "{\"code\":\"IDENTITY_VERIFICATION_ATTEMPT_EXPIRED\",\"message\":\"본인인증 시도가 만료되었습니다.\"}"),
						@ExampleObject(name = "가입 상태 충돌", value = "{\"code\":\"SIGNUP_STATE_CONFLICT\",\"message\":\"현재 가입 단계에서 처리할 수 없습니다.\"}"),
						@ExampleObject(name = "인증 미완료", value = "{\"code\":\"IDENTITY_VERIFICATION_NOT_COMPLETED\",\"message\":\"본인인증이 완료되지 않았습니다.\"}")
					}))
	@ApiResponse(responseCode = "503", description = "포트원 테스트 채널·조회 또는 저장소 사용 불가",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class),
					examples = @ExampleObject(value = "{\"code\":\"IDENTITY_VERIFICATION_UNAVAILABLE\",\"message\":\"본인인증을 처리할 수 없습니다.\"}")))
	@PostMapping("/{id}/confirm")
	ResponseEntity<IdentityVerificationConfirmResponse> confirm(
			@Parameter(description = "본인인증 시도 ID") @PathVariable("id") UUID id,
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);
}
