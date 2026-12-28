package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.notification.entity.InboxNotification;
import com.domeet.backend.domain.notification.entity.NotificationType;
import com.domeet.backend.domain.notification.entity.NotificationEvent;
import com.domeet.backend.domain.notification.repository.InboxNotificationRepository;
import com.domeet.backend.domain.notification.repository.NotificationEventRepository;
import com.domeet.backend.domain.notification.repository.PushDeliveryRepository;
import com.domeet.backend.domain.notification.entity.ChatNotificationSetting;
import com.domeet.backend.domain.notification.repository.ChatNotificationSettingRepository;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.beans.factory.annotation.Value;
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
	private final PushDeliveryRepository pushDeliveries;
	private final boolean pushEnabled;
	private final UserRepository users;
	private final ChatNotificationSettingRepository settings;

	public NotificationService(NotificationEventRepository events, InboxNotificationRepository inbox,
			LoginSessionService sessions, DatabaseClock clock, PushDeliveryRepository pushDeliveries,
			UserRepository users, ChatNotificationSettingRepository settings,
			@Value("${domeet.notification.fcm-enabled:false}") boolean pushEnabled) {
		this.events = events;
		this.inbox = inbox;
		this.sessions = sessions;
		this.clock = clock;
		this.pushDeliveries = pushDeliveries;
		this.pushEnabled = pushEnabled;
		this.users = users;
		this.settings = settings;
	}

	@Transactional(readOnly = true)
	public boolean isPushEnabled(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return users.findById(userId).orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN)).isPushEnabled();
	}

	@Transactional
	public void changePushEnabled(String authorization, boolean enabled) {
		var session = sessions.lockMemberSession(authorization);
		sessions.requireActiveMember(authorization);
		users.findById(session.userId()).orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN))
				.changePushEnabled(enabled);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public boolean isChatMuted(long userId, long roomId) {
		return settings.findById(new ChatNotificationSetting.Key(userId, roomId))
				.map(ChatNotificationSetting::isPushMuted).orElse(false);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void changeChatMuted(long userId, long roomId, boolean muted, Instant now) {
		settings.setMuted(userId, roomId, muted, now);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordSanctionNotice(long sanctionId, long userId, boolean ended, String body, Instant at) {
		var type = ended ? NotificationType.SANCTION_ENDED : NotificationType.SANCTION_ISSUED;
		var event = events.save(NotificationEvent.create(type, "USER_SANCTION", sanctionId, at));
		inbox.save(InboxNotification.create(userId, event.getId(), type, "USER_SANCTION", sanctionId, at, body));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordAppealNotice(long appealId, long sanctionId, long userId, String body, Instant at) {
		var type = NotificationType.SANCTION_APPEAL_RESOLVED;
		var event = events.save(NotificationEvent.create(type, "SANCTION_APPEAL", appealId, at));
		inbox.save(InboxNotification.create(userId, event.getId(), type, "USER_SANCTION", sanctionId, at, body));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordChatClosure(long matchId, List<Long> recipients, Instant at) {
		recordMatchNotification(matchId, NotificationType.CHAT_ROOM_CLOSED, null, null, recipients, at);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordChatReinvite(long participationId, long roomId, long userId, Instant at) {
		var type = NotificationType.CHAT_REINVITED;
		var event = events.save(NotificationEvent.create(type, "CHAT_PARTICIPATION", participationId, at));
		var notice = inbox.save(InboxNotification.create(userId, event.getId(), type, "CHAT_ROOM", roomId, at));
		if (pushEnabled) {
			pushDeliveries.enqueue(notice.getId(), userId, at);
		}
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordNewMessage(long messageId, long roomId, List<Long> recipients, Instant at) {
		if (recipients.isEmpty()) return;
		var type = NotificationType.CHAT_NEW_MESSAGE;
		var event = events.save(NotificationEvent.create(type, "CHAT_MESSAGE", messageId, at));
		for (long userId : recipients) {
			var notice = inbox.save(InboxNotification.create(userId, event.getId(), type, "CHAT_ROOM", roomId, at));
			if (pushEnabled) {
				pushDeliveries.enqueue(notice.getId(), userId, at);
			}
		}
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public boolean recordVoteReminder(long matchId, List<Long> recipients, Instant now) {
		var type = NotificationType.MATCH_VOTING_REMINDER;
		// The caller holds the match lock. Recheck after acquiring it in a fresh statement.
		if (events.existsByEventKey(type.name() + ":" + matchId)) {
			return false;
		}
		recordMatchNotification(matchId, type, "MATCH_REQUEST", matchId, recipients, now);
		return true;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordMatchVotingStarted(long matchId, List<Long> recipients, Instant startedAt) {
		recordMatchNotification(matchId, NotificationType.MATCH_VOTING_STARTED, "MATCH_REQUEST", matchId,
				recipients, startedAt);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordMatchSuccess(long matchId, long roomId, List<Long> recipients, Instant matchedAt) {
		recordMatchNotification(matchId, NotificationType.MATCH_SUCCEEDED, "CHAT_ROOM", roomId, recipients, matchedAt);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordMatchFailure(long matchId, List<Long> recipients, Instant endedAt) {
		recordMatchNotification(matchId, NotificationType.MATCH_FAILED, null, null, recipients, endedAt);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordMatchExpiration(long matchId, List<Long> recipients, Instant endedAt) {
		recordMatchNotification(matchId, NotificationType.MATCH_EXPIRED, null, null, recipients, endedAt);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void recordGroupChange(long matchId, long groupId, List<Long> recipients, Instant at) {
		var event = NotificationEvent.forGroupChange(matchId, groupId, at);
		if (!events.existsByEventKey(event.getEventKey())) {
			deliverMatchNotification(event, NotificationType.MATCH_GROUP_UPDATED, "MATCH_REQUEST", matchId, recipients, at);
		}
	}

	private void recordMatchNotification(long matchId, NotificationType type, String targetType,
			Long targetId, List<Long> recipients, Instant occurredAt) {
		deliverMatchNotification(NotificationEvent.forMatch(matchId, type, occurredAt), type, targetType, targetId, recipients, occurredAt);
	}

	private void deliverMatchNotification(NotificationEvent source, NotificationType type, String targetType,
			Long targetId, List<Long> recipients, Instant occurredAt) {
		var event = events.save(source);
		for (long userId : recipients) {
			var notice = inbox.save(InboxNotification.create(userId, event.getId(), type, targetType, targetId, occurredAt));
			if (pushEnabled && type != NotificationType.CHAT_ROOM_CLOSED) {
				pushDeliveries.enqueue(notice.getId(), userId, occurredAt);
			}
		}
	}

	@Transactional(readOnly = true)
	public boolean hasUnread(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return inbox.existsByUserIdAndReadAtIsNullAndExpiresAtAfter(userId, clock.statementTime());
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
				row.getBody(), row.getCreatedAt(), row.getReadAt(), row.getChatRoomId(), row.getMatchRequestId(),
				row.getSanctionId())).toList();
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

	public record InboxItem(long id, String type, String title, String body, Instant createdAt, Instant readAt,
			Long chatRoomId, Long matchRequestId, Long sanctionId) {
	}
}
