package com.domeet.backend.domain.group.controller.docs;

import com.domeet.backend.domain.group.dto.GroupInvitationResponse;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@Tag(name = "그룹 초대")
public interface GroupInvitationApi {

	@RequestMapping("/api/v1/groups")
	interface Issue {

		@SecurityRequirement(name = "accessBearer")
		@Operation(operationId = "issueGroupInvitation", summary = "그룹 초대 링크 발급",
				description = "정식 그룹장이 7일간 유효한 일회용 초대 링크를 발급합니다. 원문 토큰은 발급 응답에만 포함됩니다.")
		@ApiResponse(responseCode = "201", description = "초대 링크 발급",
				headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
					@Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))},
				content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = GroupInvitationResponse.Issued.class)))
		@ApiResponse(responseCode = "400", description = "잘못된 그룹 ID", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
				headers = {@Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
					@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
					@Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))},
				content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "403", description = "정식 그룹장이 아님", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "404", description = "그룹을 찾을 수 없음", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@PostMapping("/{groupId}/invitations")
		ResponseEntity<GroupInvitationResponse.Issued> issue(
				@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
				@Parameter(description = "그룹 ID", required = true) @PathVariable("groupId") long groupId);
	}

	@RequestMapping("/api/v1/group-invitations")
	interface Preview {

		@Operation(operationId = "previewGroupInvitation", summary = "그룹 초대 미리보기",
				description = "토큰을 보유한 회원에게 그룹 기본 정보만 반환합니다. 이 요청은 그룹에 가입시키지 않습니다.")
		@ApiResponse(responseCode = "200", description = "초대 그룹 미리보기",
				headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
					@Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))},
				content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = GroupInvitationResponse.Preview.class)))
		@ApiResponse(responseCode = "404", description = "GROUP_INVITATION_NOT_FOUND 또는 GROUP_NOT_FOUND", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "410", description = "GROUP_INVITATION_EXPIRED", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "409", description = "GROUP_INVITATION_ALREADY_USED 또는 GROUP_FULL", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@GetMapping("/{token}")
		ResponseEntity<GroupInvitationResponse.Preview> preview(
				@Parameter(description = "초대 토큰", required = true) @PathVariable("token") String token);
	}

	@RequestMapping("/api/v1/group-invitations")
	interface Accept {

		@SecurityRequirement(name = "accessBearer")
		@Operation(operationId = "acceptGroupInvitation", summary = "그룹 초대 수락",
				description = "로그인한 회원의 명시적 요청으로 초대를 사용하고 그룹 가입을 처리합니다.")
		@ApiResponse(responseCode = "201", description = "그룹 가입 완료",
				headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
					@Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))},
				content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = GroupInvitationResponse.Accepted.class)))
		@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
				headers = {@Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
					@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
					@Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))},
				content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "403", description = "GROUP_JOIN_FORBIDDEN", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "404", description = "GROUP_INVITATION_NOT_FOUND 또는 GROUP_NOT_FOUND", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "409", description = "GROUP_INVITATION_ALREADY_USED, GROUP_INVITATION_REISSUE_REQUIRED, GROUP_ALREADY_MEMBER, GROUP_FULL, GROUP_MEMBERSHIP_LIMIT_EXCEEDED", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "410", description = "GROUP_INVITATION_EXPIRED", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@ApiResponse(responseCode = "503", description = "GROUP_INTEGRATION_UNAVAILABLE", headers = {@Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), @Header(name = "Referrer-Policy", schema = @Schema(type = "string", example = "no-referrer"))}, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class)))
		@PostMapping("/{token}/accept")
		ResponseEntity<GroupInvitationResponse.Accepted> accept(
				@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
				@Parameter(description = "초대 토큰", required = true) @PathVariable("token") String token);
	}
}
