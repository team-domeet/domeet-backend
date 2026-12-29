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
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

@RequestMapping("/api/v1/users")
public interface UserApi {
	@Operation(operationId = "getMyProfileVisibility", summary = "내 나이·성별 공개 설정 조회",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "본인 공개 설정. 기본값 모두 비공개")
	@GetMapping("/me/profile/visibility")
	ResponseEntity<UserResponse.Visibility> getMyProfileVisibility(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "updateMyProfileVisibility", summary = "내 나이·성별 공개 설정 변경",
			description = "모든 그룹의 구성원 공개 프로필에 적용. 두 항목을 모두 지정한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "저장한 공개 설정")
	@ApiResponse(responseCode = "400", description = "필수 설정 누락 또는 잘못된 입력")
	@PutMapping("/me/profile/visibility")
	ResponseEntity<UserResponse.Visibility> updateMyProfileVisibility(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody UserRequest.Visibility request);

	@Operation(operationId = "getMyProfilePhoto", summary = "내 프로필 사진 조회",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "현재 프로필 JPEG 사진",
			content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE, schema = @Schema(type = "string", format = "binary")))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "PROFILE_SIGNUP_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "사진 또는 프로필 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "PROFILE_PHOTO_UNAVAILABLE", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/me/profile/photo", produces = MediaType.IMAGE_JPEG_VALUE)
	ResponseEntity<byte[]> getMyProfilePhoto(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "getProfileOptions", summary = "가입 및 프로필 수정 선택 목록 조회")
	@ApiResponse(responseCode = "200", description = "활성 읍면동과 관심사 목록")
	@GetMapping(path = "/profile-options", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<UserResponse.ProfileOptions> getProfileOptions();
	@Operation(operationId = "withdrawMyAccount", summary = "내 계정 탈퇴",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "회원 탈퇴 완료",
			headers = @Header(name = "X-Domeet-Google-Unlink-Subject", description = "연결된 Google 계정이 있을 때 기기에서 권한 철회에 사용할 본인의 URL 인코딩 식별자",
					schema = @Schema(type = "string")))
	@ApiResponse(responseCode = "503", description = "소셜 연결 해제 실패. 탈퇴 재시도 가능",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 회원 세션",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@DeleteMapping("/me")
	ResponseEntity<Void> withdrawMyAccount(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "uploadMyProfilePhoto", summary = "교체할 내 프로필 사진 업로드",
			description = "사진을 검증해 저장하고 사진 ID를 반환한다. 프로필 저장 요청에 ID를 제출하면 사진을 교체한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "201", description = "업로드한 사진 ID",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = UserResponse.UploadedPhoto.class)))
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "PROFILE_SIGNUP_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "USER_PROFILE_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "SIGNUP_PHOTO_UNAVAILABLE", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/me/profile/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<UserResponse.UploadedPhoto> uploadMyProfilePhoto(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@RequestPart("photo") MultipartFile photo);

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
			description = "닉네임·성별·지역·관심사·자기소개를 저장한다. 사진 ID가 있으면 본인이 업로드한 사진으로 교체한다.",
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
	@ApiResponse(responseCode = "503", description = "SIGNUP_PHOTO_UNAVAILABLE", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping(path = "/me/profile/edit-details", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<UserResponse.ProfileEdit> updateMyProfileDetails(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody UserRequest.UpdateProfileDetails request);

	@Operation(operationId = "blockUser", summary = "회원 차단",
			description = "이미 차단한 회원이면 그대로 성공한다. 상대에게 알리지 않는다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "차단 완료")
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST, USER_BLOCK_SELF_NOT_ALLOWED",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "USER_BLOCK_TARGET_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/me/blocks", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> blockUser(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody UserRequest.Block request);

	@Operation(operationId = "unblockUser", summary = "회원 차단 해제",
			description = "차단하지 않은 회원이어도 그대로 성공한다.", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "차단 해제 완료")
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@DeleteMapping("/me/blocks/{targetUserId}")
	ResponseEntity<Void> unblockUser(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long targetUserId);

	@Operation(operationId = "listBlockedUsers", summary = "내 차단 목록 조회", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "차단한 회원 목록",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/me/blocks", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<UserResponse.BlockedUsers> listBlockedUsers(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);
}
