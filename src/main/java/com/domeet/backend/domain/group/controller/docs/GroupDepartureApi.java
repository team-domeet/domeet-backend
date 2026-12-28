package com.domeet.backend.domain.group.controller.docs;

import com.domeet.backend.domain.group.dto.GroupDepartureRequest;
import com.domeet.backend.domain.group.dto.GroupDepartureResponse;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

@Tag(name = "그룹 탈퇴·위임")
public interface GroupDepartureApi {
	@GetMapping("/api/v1/groups/{groupId}/management")
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getGroupManagement", summary = "소속 그룹 관리 권한과 위임 후보 조회")
	@ApiResponse(responseCode = "200", description = "현재 본인 권한과 위임 후보")
	@ApiResponse(responseCode = "404", description = "활성 그룹 또는 소속 없음")
	ResponseEntity<GroupDepartureResponse.Management> management(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId);


	@GetMapping("/api/v1/groups/{groupId}/leadership-delegations/pending")
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "getPendingGroupLeadershipDelegations", summary = "받은 그룹장 위임 요청 조회", description = "현재 로그인 회원에게 지정된 활성 그룹의 대기 위임 요청을 조회합니다.")
	@ApiResponse(responseCode = "200", description = "대기 위임 요청 목록", content = @Content(schema = @Schema(implementation = GroupDepartureResponse.PendingDelegations.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "GROUP_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	ResponseEntity<GroupDepartureResponse.PendingDelegations> pending(@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId);

	@DeleteMapping("/api/v1/groups/{groupId}/members/me")
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "leaveGroup", summary = "그룹 탈퇴", description = "본인의 그룹 멤버십을 종료합니다. 다른 활성 멤버가 있는 그룹장은 위임 수락 뒤 탈퇴하고, 마지막 멤버는 그룹을 자동 해체합니다.")
	@ApiResponse(responseCode = "204", description = "그룹 탈퇴 완료")
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "GROUP_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "다른 활성 멤버가 있는 그룹장의 직접 탈퇴: GROUP_LEADER_DELEGATION_REQUIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "GROUP_INTEGRATION_UNAVAILABLE", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	ResponseEntity<Void> leave(@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId);

	@PostMapping(value = "/api/v1/groups/{groupId}/leadership-delegations", consumes = MediaType.APPLICATION_JSON_VALUE)
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "createGroupLeadershipDelegation", summary = "그룹장 위임 요청", description = "현재 그룹장이 활성 그룹원을 지정합니다. 요청은 24시간 유효하며 새 요청은 대기 요청을 취소합니다.")
	@ApiResponse(responseCode = "201", description = "그룹장 위임 요청 생성", content = @Content(schema = @Schema(implementation = GroupDepartureResponse.DelegationCreated.class)))
	@ApiResponse(responseCode = "400", description = "요청 본문 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "정식 그룹장이 아님", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "GROUP_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "GROUP_DELEGATION_CONFLICT 또는 GROUP_LEADERSHIP_LIMIT_EXCEEDED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	ResponseEntity<GroupDepartureResponse.DelegationCreated> delegate(@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId, @Valid @RequestBody GroupDepartureRequest.CreateDelegation request);

	@PostMapping("/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/accept")
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "acceptGroupLeadershipDelegation", summary = "그룹장 위임 수락", description = "지정 대상이 수락하면 그룹장 변경과 요청 그룹장의 탈퇴를 원자 처리합니다.")
	@ApiResponse(responseCode = "204", description = "수락 및 그룹장 변경 완료")
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "GROUP_DELEGATION_TARGET_ONLY", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "GROUP_DELEGATION_NOT_FOUND 또는 GROUP_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "GROUP_DELEGATION_CONFLICT, GROUP_LEADERSHIP_LIMIT_EXCEEDED 또는 만료", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	ResponseEntity<Void> acceptDelegation(@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId, @PathVariable("delegationId") long delegationId);

	@PostMapping("/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/reject")
	@SecurityRequirement(name = "accessBearer")
	@Operation(operationId = "rejectGroupLeadershipDelegation", summary = "그룹장 위임 거절", description = "지정 대상이 위임 요청을 거절합니다. 기존 그룹장과 멤버십은 유지됩니다.")
	@ApiResponse(responseCode = "204", description = "위임 요청 거절")
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "GROUP_DELEGATION_TARGET_ONLY", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "GROUP_DELEGATION_NOT_FOUND 또는 GROUP_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "GROUP_DELEGATION_CONFLICT 또는 만료", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	ResponseEntity<Void> rejectDelegation(@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("groupId") long groupId, @PathVariable("delegationId") long delegationId);
}
