package com.domeet.backend.domain.notification.repository;

import com.domeet.backend.domain.notification.entity.NotificationEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationEventRepository extends JpaRepository<NotificationEvent, Long> {
	boolean existsByEventKey(String eventKey);
}
