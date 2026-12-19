package com.domeet.backend.domain.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class NotificationRequest {
	@Schema(name = "PushSettingsRequest")
	public record PushSettings(@NotNull @Schema(description = "전체 푸시 수신 여부") Boolean pushEnabled) {
	}

	private NotificationRequest() {
	}

	public enum Platform {
		ANDROID, IOS
	}

	@Schema(name = "RegisterPushTokenRequest")
	public record RegisterPushToken(
			@NotNull @Size(min = 1, max = 500) @Pattern(regexp = "\\S+")
			@Schema(description = "현재 앱 설치의 푸시 토큰") String token,
			@NotNull @Schema(description = "기기 플랫폼") Platform platform) {
	}
}
