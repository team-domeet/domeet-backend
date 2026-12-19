package com.domeet.backend.domain.notification.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "notification_push_deliveries")
public class PushDelivery {
	@Id
	private Long id;

	protected PushDelivery() {
	}
}
