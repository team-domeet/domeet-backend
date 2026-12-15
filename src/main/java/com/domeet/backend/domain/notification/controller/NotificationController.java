package com.domeet.backend.domain.notification.controller;

import com.domeet.backend.domain.notification.controller.docs.NotificationApi;
import com.domeet.backend.domain.notification.dto.NotificationResponse;
import com.domeet.backend.domain.notification.service.NotificationService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NotificationController implements NotificationApi {
	private final NotificationService notifications;

	public NotificationController(NotificationService notifications) {
		this.notifications = notifications;
	}

	@Override
	public ResponseEntity<Void> markRead(String authorization, long notificationId) {
		notifications.markRead(authorization, notificationId);
		return ResponseEntity.noContent().build();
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
