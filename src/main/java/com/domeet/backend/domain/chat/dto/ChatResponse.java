package com.domeet.backend.domain.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public final class ChatResponse {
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
