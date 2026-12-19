package com.domeet.backend.domain.chat.dto;

import com.domeet.backend.domain.report.dto.ReportRequest.ReportReason;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class ChatRequest {
	@Schema(name = "ChatPushSettingsRequest")
	public record PushSettings(@NotNull @Schema(description = "채팅방 푸시 음소거 여부") Boolean pushMuted) {
	}

	@Schema(name = "ChatMessageReportRequest")
	public record MessageReport(@NotNull ReportReason reason,
			@Size(max = 1000) @Pattern(regexp = "[^\\x00]*") String description) {
	}

	@Schema(name = "ChatReadPositionRequest")
	public record ReadPosition(
			@Schema(description = "현재 참여 구간에서 마지막으로 읽은 메시지 ID") @NotNull @Positive Long messageId) {
	}

	private ChatRequest() {
	}

	@Schema(name = "ChatTextMessageRequest")
	public record TextMessage(
			@Schema(description = "재전송 시 유지하는 클라이언트 메시지 ID") @NotNull UUID clientMessageId,
			@Schema(description = "텍스트 메시지 본문") @NotBlank @Pattern(regexp = "[^\\x00]*") String content) {
	}
}
