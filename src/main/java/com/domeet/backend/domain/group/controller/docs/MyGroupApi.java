package com.domeet.backend.domain.group.controller.docs;

import com.domeet.backend.domain.group.dto.MyGroupRequest;
import com.domeet.backend.domain.group.dto.MyGroupResponse;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

@Tag(name = "내 그룹")
public interface MyGroupApi {

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getMyGroups", summary = "내 활성 그룹과 현재 선택 그룹 조회",
			description = "계정에 저장된 선택 그룹과 본인의 활성 그룹 목록을 반환합니다. 최초 조회 또는 저장된 그룹 소속이 종료된 경우 가장 최근 가입한 유효 그룹을 선택합니다. API 경로와 필드는 원본 Notion 명세에서 확인되지 않은 제안 계약입니다.")
	@ApiResponse(responseCode = "200", description = "내 그룹 목록", headers = @io.swagger.v3.oas.annotations.headers.Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), content = @Content(schema = @Schema(implementation = MyGroupResponse.Groups.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/users/me/groups")
	ResponseEntity<MyGroupResponse.Groups> getMyGroups(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "selectMyGroup", summary = "현재 그룹 선택",
			description = "본인의 활성 그룹 소속을 확인한 뒤 계정 단위로 저장합니다. 선택은 모든 기기에서 공유됩니다. 경로와 필드는 제안 계약입니다.")
	@ApiResponse(responseCode = "200", description = "현재 그룹 선택 완료", headers = @io.swagger.v3.oas.annotations.headers.Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")), content = @Content(schema = @Schema(implementation = MyGroupResponse.Selected.class)))
	@ApiResponse(responseCode = "400", description = "요청 본문 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "본인의 활성 소속이 아닌 그룹", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping(value = "/api/v1/users/me/groups/selected", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<MyGroupResponse.Selected> selectMyGroup(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody MyGroupRequest.Select request);
}
