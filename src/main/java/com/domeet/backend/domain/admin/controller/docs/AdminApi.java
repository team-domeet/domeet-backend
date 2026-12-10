package com.domeet.backend.domain.admin.controller.docs;

import com.domeet.backend.domain.admin.dto.AdminRequest;
import com.domeet.backend.domain.admin.dto.AdminResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

public interface AdminApi {
	@PostMapping("/api/v1/admin/users/{userId}/temporary-restrictions")
	@Operation(summary = "조사 중 임시 이용 제한 시작", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "201", description = "임시 제한 시작")
	@ApiResponse(responseCode = "400", description = "잘못된 기간 또는 사유")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	@ApiResponse(responseCode = "404", description = "활성 사용자를 찾을 수 없음")
	@ApiResponse(responseCode = "409", description = "이미 임시 제한 중")
	ResponseEntity<AdminResponse.Restriction> start(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long userId, @Valid @RequestBody AdminRequest.StartRestriction request);

	@PostMapping("/api/v1/admin/users/{userId}/temporary-restrictions/{restrictionId}/releases")
	@Operation(summary = "조사 중 임시 이용 제한 수동 해제", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "임시 제한 해제")
	@ApiResponse(responseCode = "400", description = "잘못된 대상 또는 사유")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	@ApiResponse(responseCode = "404", description = "해제할 수 있는 임시 제한 없음")
	ResponseEntity<Void> release(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long userId, @PathVariable @Positive long restrictionId,
			@Valid @RequestBody AdminRequest.ReleaseRestriction request);

	@GetMapping("/api/v1/users/me/temporary-restriction")
	@Operation(summary = "내 임시 이용 제한 상태", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "임시 제한 여부와 안내에 필요한 시각")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	ResponseEntity<AdminResponse.RestrictionStatus> readOwn(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);
}
