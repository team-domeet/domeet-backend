package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.notification.repository.InboxNotificationRepository;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class NotificationRetentionPostgresTests {
	@Autowired private JdbcClient jdbc;
	@Autowired private NotificationRetentionService retention;
	@Autowired private InboxNotificationRepository inbox;
	@Autowired private TransactionTemplate transactions;

	@Test
	@Transactional
	void removesOnlyExpiredNotificationsInBoundedBatches() {
		long userId = createUser();
		// 테스트가 만든 501건만 일괄 삭제 수에 포함한다. 테스트 종료 시 롤백한다.
		jdbc.sql("DELETE FROM notifications WHERE expires_at <= statement_timestamp()").update();
		String eventPrefix = UUID.randomUUID() + ":";
		jdbc.sql("""
				WITH batch_events AS (
					INSERT INTO notification_events (event_key, type, created_at)
					SELECT :prefix || n, 'MATCH_SUCCEEDED', statement_timestamp() - interval '30 days'
					FROM generate_series(1, 501) n
					RETURNING id
				)
				INSERT INTO notifications (user_id, event_id, type, title, body, created_at, expires_at)
				SELECT :user, id, 'MATCH_SUCCEEDED', '알림', '보관 기간 테스트',
				       statement_timestamp() - interval '30 days', statement_timestamp()
				FROM batch_events
				""").param("prefix", eventPrefix).param("user", userId).update();
		long activeEvent = createEvent(eventPrefix + "active");
		long activeNotification = createActiveNotification(userId, activeEvent);

		assertEquals(500, retention.deleteExpiredNotifications());
		assertEquals(1, retention.deleteExpiredNotifications());
		assertEquals(0, retention.deleteExpiredNotifications());
		assertTrue(inbox.existsById(activeNotification));
		assertEquals(502, jdbc.sql("SELECT count(*) FROM notification_events WHERE event_key LIKE :prefix")
				.param("prefix", eventPrefix + "%").query(Integer.class).single());
	}

	@Test
	@Transactional
	void removesExpiredMessageEventsAfterTheirLastNotificationExpires() {
		long userId = createUser();
		long eventId = jdbc.sql("""
				INSERT INTO notification_events (event_key,type,created_at)
				VALUES (:key,'CHAT_NEW_MESSAGE',statement_timestamp()-interval '30 days') RETURNING id
				""").param("key", UUID.randomUUID().toString()).query(Long.class).single();
		long noticeId = createActiveNotification(userId, eventId);
		retention.deleteExpiredNotifications();
		assertEquals(1, jdbc.sql("SELECT count(*) FROM notification_events WHERE id=:id").param("id", eventId).query(Integer.class).single());
		jdbc.sql("UPDATE notifications SET created_at=statement_timestamp()-interval '30 days', expires_at=statement_timestamp() WHERE id=:id")
				.param("id", noticeId).update();
		retention.deleteExpiredNotifications();
		assertEquals(0, jdbc.sql("SELECT count(*) FROM notification_events WHERE id=:id").param("id", eventId).query(Integer.class).single());
	}

	@Test
	void skipsRowsLockedByAnotherTransaction() throws Exception {
		long userId = createUser();
		long eventId = createEvent(UUID.randomUUID().toString());
		long notificationId = createActiveNotification(userId, eventId);
		try (var executor = Executors.newSingleThreadExecutor()) {
			// 같은 만료 시각으로 잠금 중과 해제 후를 비교한다. 다른 회원의 알림 수에 의존하지 않는다.
			Instant cutoff = transactions.execute(status -> {
				Instant expiresAt = jdbc.sql("SELECT expires_at FROM notifications WHERE id=:id FOR UPDATE")
						.param("id", notificationId).query(Instant.class).single();
				var skipped = executor.submit(() -> survivesCleanup(notificationId, expiresAt));
				assertTrue(org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> skipped.get(10, TimeUnit.SECONDS)));
				return expiresAt;
			});
			assertFalse(survivesCleanup(notificationId, cutoff));
		} finally {
			jdbc.sql("DELETE FROM notifications WHERE id=:id").param("id", notificationId).update();
			jdbc.sql("DELETE FROM notification_events WHERE id=:id").param("id", eventId).update();
			jdbc.sql("DELETE FROM users WHERE id=:id").param("id", userId).update();
		}
	}

	private boolean survivesCleanup(long notificationId, Instant cutoff) {
		return transactions.execute(status -> {
			// 테스트용 미래 시각으로 다른 알림까지 영구 삭제하지 않도록 항상 롤백한다.
			status.setRollbackOnly();
			inbox.deleteExpiredBatch(cutoff, 500);
			return inbox.existsById(notificationId);
		});
	}

	private long createUser() {
		return jdbc.sql("INSERT INTO users (status) VALUES ('ACTIVE') RETURNING id").query(Long.class).single();
	}

	private long createEvent(String key) {
		return jdbc.sql("""
				INSERT INTO notification_events (event_key, type, created_at)
				VALUES (:key, 'MATCH_SUCCEEDED', statement_timestamp()) RETURNING id
				""").param("key", key).query(Long.class).single();
	}

	private long createActiveNotification(long userId, long eventId) {
		return jdbc.sql("""
				INSERT INTO notifications (user_id, event_id, type, title, body, created_at, expires_at)
				VALUES (:user, :event, 'MATCH_SUCCEEDED', '알림', '보존 테스트',
				        statement_timestamp(), statement_timestamp() + interval '30 days') RETURNING id
				""").param("user", userId).param("event", eventId).query(Long.class).single();
	}
}
