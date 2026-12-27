package com.domeet.backend.domain.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class NotificationResponse {
	@Schema(name = "PushSettingsResponse")
	public record PushSettings(@Schema(description = "전체 푸시 수신 여부") boolean pushEnabled) {
	}

	private NotificationResponse() {
	}

	@Schema(name = "NotificationUnreadStatus")
	public record UnreadStatus(@Schema(description = "미만료 미확인 알림 존재 여부") boolean hasUnread) {
	}

	@Schema(name = "NotificationInboxPage")
	public record InboxPage(
			@Schema(description = "현재 계정의 알림 목록") List<InboxItem> notifications,
			@Schema(description = "다음 페이지의 beforeId. 마지막 페이지면 null", nullable = true) Long nextBeforeId) {
	}

	@Schema(name = "NotificationInboxItem")
	public record InboxItem(
			@Schema(description = "알림 ID") long id,
			@Schema(description = "알림 종류", example = "MATCH_SUCCEEDED") String type,
			@Schema(description = "제목") String title,
			@Schema(description = "내용") String body,
			@Schema(description = "생성 시각") Instant createdAt,
			@Schema(description = "읽음 시각. 미확인이면 null", nullable = true) Instant readAt,
			@Schema(description = "현재 접근 가능한 채팅방 ID. 접근할 수 없으면 null", nullable = true) Long chatRoomId,
			@Schema(description = "현재 접근 가능한 진행 중 투표의 매칭 요청 ID", nullable = true) Long matchRequestId,
			@Schema(description = "제재 통지에 연결된 본인의 제재 ID", nullable = true) Long sanctionId) {
	}
}
