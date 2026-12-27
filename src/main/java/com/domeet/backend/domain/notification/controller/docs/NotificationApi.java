package com.domeet.backend.domain.notification.controller.docs;

import com.domeet.backend.domain.notification.dto.NotificationResponse;
import com.domeet.backend.domain.notification.dto.NotificationRequest;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

public interface NotificationApi {
	@Operation(operationId = "getPushSettings", summary = "전체 푸시 수신 설정 조회", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "조회 완료")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "403", description = "이용 제한 계정")
	@GetMapping("/api/v1/notifications/push-settings")
	ResponseEntity<NotificationResponse.PushSettings> getPushSettings(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "updatePushSettings", summary = "전체 푸시 수신 설정 변경", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "변경 완료")
	@ApiResponse(responseCode = "400", description = "잘못된 입력")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "403", description = "이용 제한 계정")
	@PutMapping(path = "/api/v1/notifications/push-settings", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> updatePushSettings(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody NotificationRequest.PushSettings request);

	@Operation(operationId = "registerMyPushToken", summary = "현재 기기의 푸시 토큰 등록 또는 교체",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "등록 완료")
	@ApiResponse(responseCode = "400", description = "토큰 또는 플랫폼 형식 오류")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "403", description = "이용 제한 계정")
	@PutMapping(path = "/api/v1/notifications/push-token", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> registerPushToken(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Valid @RequestBody NotificationRequest.RegisterPushToken request);

	@Operation(operationId = "unregisterMyPushToken", summary = "현재 기기의 푸시 토큰 등록 해제",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "해제 완료")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@DeleteMapping("/api/v1/notifications/push-token")
	ResponseEntity<Void> unregisterPushToken(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

	@Operation(operationId = "markMyNotificationRead", summary = "내 앱 내 알림 읽음 처리",
			description = "미만료 본인 알림의 최초 읽음 시각을 저장한다. 다시 열어도 기존 읽음 시각을 유지한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "읽음 처리 완료")
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "NOTIFICATION_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping("/api/v1/notifications/{notificationId}/read")
	ResponseEntity<Void> markRead(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@Parameter(description = "알림 ID") @PathVariable("notificationId") long notificationId);

	@Operation(operationId = "getMyUnreadNotificationStatus", summary = "홈 미확인 알림 여부 조회",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "본인의 미만료 알림 중 미확인 여부")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "403", description = "이용 제한 계정")
	@GetMapping("/api/v1/notifications/unread-status")
	ResponseEntity<NotificationResponse.UnreadStatus> unreadStatus(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);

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
