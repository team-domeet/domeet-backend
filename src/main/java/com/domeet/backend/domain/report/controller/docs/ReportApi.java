package com.domeet.backend.domain.report.controller.docs;

import com.domeet.backend.domain.report.dto.ReportResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

public interface ReportApi {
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
