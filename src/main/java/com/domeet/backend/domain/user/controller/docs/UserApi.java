package com.domeet.backend.domain.user.controller.docs;

import com.domeet.backend.domain.user.dto.UserResponse;
import com.domeet.backend.domain.user.dto.UserRequest;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@RequestMapping("/api/v1/users")
public interface UserApi {
	@Operation(operationId = "getMyProfile", summary = "내 프로필 조회", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "본인 프로필",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = UserResponse.Profile.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "PROFILE_SIGNUP_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "USER_PROFILE_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/me/profile", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<UserResponse.Profile> getMyProfile(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "getMyProfileForEdit", summary = "내 프로필 수정 화면 초기값 조회",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "수정 화면에 필요한 본인 프로필",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = UserResponse.ProfileEdit.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "PROFILE_SIGNUP_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "USER_PROFILE_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/me/profile/edit-details", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<UserResponse.ProfileEdit> getMyProfileForEdit(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "updateMyProfileDetails", summary = "내 프로필 기본 정보 저장",
			description = "닉네임·성별·지역·관심사·자기소개를 저장하고 최신 프로필을 반환한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "저장된 본인 프로필",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = UserResponse.ProfileEdit.class)))
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "PROFILE_SIGNUP_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "USER_PROFILE_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping(path = "/me/profile/edit-details", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<UserResponse.ProfileEdit> updateMyProfileDetails(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody UserRequest.UpdateProfileDetails request);
}
