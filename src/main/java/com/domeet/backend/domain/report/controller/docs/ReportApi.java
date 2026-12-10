package com.domeet.backend.domain.report.controller.docs;

import com.domeet.backend.domain.report.dto.ReportRequest;
import com.domeet.backend.domain.report.dto.ReportResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Positive;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

public interface ReportApi {
	@PostMapping("/api/v1/users/{targetId}/reports")
	@Operation(summary = "사용자 프로필 신고", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "201", description = "신고 접수")
	@ApiResponse(responseCode = "400", description = "잘못된 요청")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "404", description = "신고 대상을 찾을 수 없음")
	@ApiResponse(responseCode = "409", description = "중복 미처리 신고")
	@ApiResponse(responseCode = "503", description = "사진 증거 보존 불가")
	ResponseEntity<ReportResponse.Receipt> reportUser(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long targetId, @Valid @RequestBody ReportRequest.ProfileReport request);

	@PostMapping("/api/v1/groups/{targetId}/reports")
	@Operation(summary = "그룹 프로필 신고", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "201", description = "신고 접수")
	@ApiResponse(responseCode = "400", description = "잘못된 요청")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "404", description = "신고 대상을 찾을 수 없음")
	@ApiResponse(responseCode = "409", description = "중복 미처리 신고")
	@ApiResponse(responseCode = "503", description = "사진 증거 보존 불가")
	ResponseEntity<ReportResponse.Receipt> reportGroup(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long targetId, @Valid @RequestBody ReportRequest.ProfileReport request);

	@GetMapping("/api/v1/users/me/reports/{reportId}")
	@Operation(summary = "내 신고 처리 상태", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "신고 처리 상태")
	@ApiResponse(responseCode = "400", description = "잘못된 신고 ID")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "404", description = "조회할 수 없는 신고")
	ResponseEntity<ReportResponse.Status> readOwnStatus(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long reportId);

	@PostMapping("/api/v1/admin/reports/{reportId}/reviews")
	@Operation(summary = "신고 검토 시작", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "검토 시작")
	@ApiResponse(responseCode = "400", description = "잘못된 신고 ID")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	@ApiResponse(responseCode = "404", description = "조회할 수 없는 신고")
	@ApiResponse(responseCode = "409", description = "검토를 시작할 수 없는 상태")
	ResponseEntity<Void> startReview(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long reportId);

	@PostMapping("/api/v1/admin/reports/{reportId}/no-action-resolutions")
	@Operation(summary = "조치 없이 신고 처리 완료", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "처리 완료")
	@ApiResponse(responseCode = "400", description = "잘못된 신고 ID")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	@ApiResponse(responseCode = "404", description = "조회할 수 없는 신고")
	@ApiResponse(responseCode = "409", description = "처리를 완료할 수 없는 상태")
	ResponseEntity<Void> completeWithoutAction(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long reportId);

	@PostMapping("/api/v1/admin/reports/{reportId}/evidence-retention-extensions")
	@Operation(summary = "신고 증거 보존 기간 연장", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "연장된 증거 수")
	@ApiResponse(responseCode = "400", description = "잘못된 연장 근거 또는 시각")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	@ApiResponse(responseCode = "404", description = "조회할 수 없는 신고")
	@ApiResponse(responseCode = "409", description = "연장할 수 있는 증거 없음")
	ResponseEntity<ReportResponse.RetentionResult> extendEvidence(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long reportId, @Valid @RequestBody ReportRequest.RetentionExtension request);

	@GetMapping("/api/v1/admin/reports")
	@Operation(summary = "운영자 신고 목록", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "신고 목록")
	@ApiResponse(responseCode = "400", description = "유효하지 않은 커서")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	ResponseEntity<ReportResponse.Page> list(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@RequestParam(required = false) @Positive Long beforeId);

	@GetMapping("/api/v1/admin/reports/{reportId}")
	@Operation(summary = "운영자 신고 상세 및 증거 조회", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "신고 상세와 유효한 증거")
	@ApiResponse(responseCode = "400", description = "잘못된 신고 ID")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	@ApiResponse(responseCode = "404", description = "조회할 수 없는 신고")
	ResponseEntity<ReportResponse.Detail> read(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long reportId);

	@GetMapping(value = "/api/v1/admin/reports/{reportId}/evidence/{evidenceId}/images/{position}",
			produces = MediaType.IMAGE_JPEG_VALUE)
	@Operation(summary = "운영자 신고 증거 사진 조회", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "보존 중인 증거 사진",
			content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE, schema = @Schema(type = "string", format = "binary")))
	@ApiResponse(responseCode = "400", description = "잘못된 신고·증거 ID 또는 사진 위치")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 액세스 토큰")
	@ApiResponse(responseCode = "403", description = "운영자 권한 없음")
	@ApiResponse(responseCode = "404", description = "조회할 수 없는 사진")
	ResponseEntity<byte[]> readImage(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable @Positive long reportId, @PathVariable @Positive long evidenceId,
			@PathVariable @Positive short position);
}
