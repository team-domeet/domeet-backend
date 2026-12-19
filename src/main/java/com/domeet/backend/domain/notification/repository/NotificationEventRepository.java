package com.domeet.backend.domain.notification.repository;

import com.domeet.backend.domain.notification.entity.NotificationEvent;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationEventRepository extends JpaRepository<NotificationEvent, Long> {
	boolean existsByEventKey(String eventKey);

	@Modifying
	@Query(value = """
			DELETE FROM notification_events WHERE id IN (
			    SELECT e.id FROM notification_events e WHERE e.type = 'CHAT_NEW_MESSAGE' AND e.created_at <= :cutoff
			      AND NOT EXISTS (SELECT 1 FROM notifications n WHERE n.event_id = e.id)
			    ORDER BY e.id LIMIT :batchSize FOR UPDATE SKIP LOCKED
			)
			""", nativeQuery = true)
	int deleteExpiredMessageEvents(Instant cutoff, int batchSize);
}
