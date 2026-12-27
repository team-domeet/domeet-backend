package com.domeet.backend.domain.notification.controller;

import com.domeet.backend.domain.notification.controller.docs.NotificationApi;
import com.domeet.backend.domain.notification.dto.NotificationRequest;
import com.domeet.backend.domain.notification.dto.NotificationResponse;
import com.domeet.backend.domain.notification.service.NotificationService;
import com.domeet.backend.domain.notification.service.PushTokenService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NotificationController implements NotificationApi {
	private final NotificationService notifications;
	private final PushTokenService pushTokens;

	public NotificationController(NotificationService notifications, PushTokenService pushTokens) {
		this.notifications = notifications;
		this.pushTokens = pushTokens;
	}

	@Override
	public ResponseEntity<NotificationResponse.PushSettings> getPushSettings(String authorization) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new NotificationResponse.PushSettings(notifications.isPushEnabled(authorization)));
	}

	@Override
	public ResponseEntity<Void> updatePushSettings(String authorization, NotificationRequest.PushSettings request) {
		notifications.changePushEnabled(authorization, request.pushEnabled());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> registerPushToken(String authorization, NotificationRequest.RegisterPushToken request) {
		pushTokens.register(authorization, request.token(), request.platform().name());
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<Void> unregisterPushToken(String authorization) {
		pushTokens.unregister(authorization);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<Void> markRead(String authorization, long notificationId) {
		notifications.markRead(authorization, notificationId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<NotificationResponse.UnreadStatus> unreadStatus(String authorization) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new NotificationResponse.UnreadStatus(notifications.hasUnread(authorization)));
	}

	@Override
	public ResponseEntity<NotificationResponse.InboxPage> list(String authorization, Long beforeId) {
		var page = notifications.listInbox(authorization, beforeId);
		var items = page.notifications().stream().map(item -> new NotificationResponse.InboxItem(item.id(),
				item.type(), item.title(), item.body(), item.createdAt(), item.readAt(), item.chatRoomId(),
				item.matchRequestId(), item.sanctionId())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new NotificationResponse.InboxPage(items, page.nextBeforeId()));
	}
}
