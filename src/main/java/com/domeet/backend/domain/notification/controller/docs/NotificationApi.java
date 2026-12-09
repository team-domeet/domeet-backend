package com.domeet.backend.domain.notification.controller.docs;

import com.domeet.backend.domain.notification.dto.NotificationResponse;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

public interface NotificationApi {
	@Operation(operationId = "listMyNotifications", summary = "내 앱 내 알림 조회",
			description = "유효한 본인 알림을 ID 내림차순으로 최대 30건씩 조회한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "내 알림 목록",
			content = @Content(schema = @Schema(implementation = NotificationResponse.InboxPage.class)))
	@ApiResponse(responseCode = "400", description = "잘못된 beforeId",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping("/api/v1/notifications")
	ResponseEntity<NotificationResponse.InboxPage> list(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "다음 페이지 기준 알림 ID") @RequestParam(value = "beforeId", required = false) Long beforeId);
}
