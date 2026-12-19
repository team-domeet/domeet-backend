package com.domeet.backend.domain.notification.repository;

import com.domeet.backend.domain.notification.entity.ChatNotificationSetting;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ChatNotificationSettingRepository extends JpaRepository<ChatNotificationSetting, ChatNotificationSetting.Key> {
	@Modifying
	@Query(value = """
			INSERT INTO chat_notification_settings (user_id, chat_room_id, push_muted, updated_at)
			VALUES (:userId, :roomId, :muted, :now)
			ON CONFLICT (user_id, chat_room_id) DO UPDATE SET push_muted = EXCLUDED.push_muted, updated_at = EXCLUDED.updated_at
			""", nativeQuery = true)
	void setMuted(long userId, long roomId, boolean muted, Instant now);
}
