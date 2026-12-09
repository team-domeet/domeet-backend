package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.notification.entity.InboxNotification;
import com.domeet.backend.domain.notification.entity.NotificationEvent;
import com.domeet.backend.domain.notification.repository.InboxNotificationRepository;
import com.domeet.backend.domain.notification.repository.NotificationEventRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
	private static final int PAGE_SIZE = 30;
	private final NotificationEventRepository events;
	private final InboxNotificationRepository inbox;
	private final LoginSessionService sessions;
	private final DatabaseClock clock;

	public NotificationService(NotificationEventRepository events, InboxNotificationRepository inbox,
			LoginSessionService sessions, DatabaseClock clock) {
		this.events = events;
		this.inbox = inbox;
		this.sessions = sessions;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordMatchSuccess(long matchId, long roomId, List<Long> recipients, Instant matchedAt) {
		var event = events.save(NotificationEvent.matchSucceeded(matchId, matchedAt));
		inbox.saveAll(recipients.stream()
				.map(userId -> InboxNotification.matchSucceeded(userId, event.getId(), roomId, matchedAt)).toList());
	}

	@Transactional(readOnly = true)
	public InboxPage listInbox(String authorization, Long beforeId) {
		long userId = sessions.requireActiveMember(authorization);
		if (beforeId != null && beforeId <= 0) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var rows = inbox.findInbox(userId, clock.statementTime(), beforeId == null ? Long.MAX_VALUE : beforeId,
				PageRequest.of(0, PAGE_SIZE + 1));
		var items = rows.stream().limit(PAGE_SIZE).map(row -> new InboxItem(row.getId(), row.getType(), row.getTitle(),
				row.getBody(), row.getCreatedAt(), row.getReadAt(), row.getChatRoomId())).toList();
		return new InboxPage(items, rows.size() > PAGE_SIZE ? items.getLast().id() : null);
	}

	@Transactional
	public void markRead(String authorization, long notificationId) {
		long userId = sessions.requireActiveMember(authorization);
		if (inbox.markRead(notificationId, userId) == 0) {
			throw new CustomException(ErrorCode.NOTIFICATION_NOT_FOUND);
		}
	}

	public record InboxPage(List<InboxItem> notifications, Long nextBeforeId) {
	}

	public record InboxItem(long id, String type, String title, String body, Instant createdAt, Instant readAt, Long chatRoomId) {
	}
}
