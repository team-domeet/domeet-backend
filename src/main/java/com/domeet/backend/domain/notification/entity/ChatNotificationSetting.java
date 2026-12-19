package com.domeet.backend.domain.notification.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

@Entity
@Table(name = "chat_notification_settings")
@IdClass(ChatNotificationSetting.Key.class)
public class ChatNotificationSetting {
	@Id
	private Long userId;
	@Id
	private Long chatRoomId;
	private boolean pushMuted;
	private Instant updatedAt;

	protected ChatNotificationSetting() {
	}

	public boolean isPushMuted() {
		return pushMuted;
	}

	public record Key(Long userId, Long chatRoomId) implements Serializable {
	}
}
