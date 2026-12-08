package com.domeet.backend.domain.matching.controller.docs;

import com.domeet.backend.domain.matching.dto.MatchingResponse;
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
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@Tag(name = "매칭")
@RequestMapping("/api/v1/groups")
public interface MatchingApi {

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "createMatchRequest", summary = "그룹 간 참여 신청",
			description = "현재 선택 그룹과 상대 그룹의 자격을 검증하고 양쪽 투표를 즉시 시작합니다. 상세 API 경로·응답은 기능 명세에 정의되어 있지 않아 제안 계약입니다.")
	@ApiResponse(responseCode = "201", description = "매칭 요청과 양쪽 투표 진행 생성",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = MatchingResponse.Created.class)))
	@ApiResponse(responseCode = "400", description = "그룹 ID 경로 값이 올바르지 않음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰·회원·세션",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "신청 그룹의 활성 회원이 아님", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "대상 그룹 없음 또는 해체됨", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "신청 불가 조건·한도·중복·재신청 대기", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "현재 선택 그룹 연동을 사용할 수 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/{targetGroupId}/match-requests")
	ResponseEntity<MatchingResponse.Created> create(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "신청 대상 그룹 ID", required = true) @PathVariable("targetGroupId") long targetGroupId);
}
