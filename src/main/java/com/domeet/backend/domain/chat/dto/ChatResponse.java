package com.domeet.backend.domain.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

public final class ChatResponse {
	@Schema(name = "ChatTextMessageResponse")
	public record SentMessage(
			@Schema(description = "메시지 ID") long id,
			@Schema(description = "채팅방 ID") long roomId,
			@Schema(description = "클라이언트 메시지 ID") UUID clientMessageId,
			@Schema(description = "텍스트 메시지 본문") String content,
			@Schema(description = "최초 전송 시각") Instant createdAt) {
	}
	private ChatResponse() {
	}

	@Schema(name = "ChatRoomSummary")
	public record RoomSummary(
			@Schema(description = "채팅방 ID") long roomId,
			@Schema(description = "그룹 ID") long groupId,
			@Schema(description = "그룹 이름") String groupName,
			@Schema(description = "그룹 사진 저장 키", nullable = true) String profileImageKey) {
	}
}
