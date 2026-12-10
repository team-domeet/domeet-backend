package com.domeet.backend.domain.admin.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "user_sanctions")
public class UserSanction {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private long userId;
	private String type;
	private String reason;
	private Instant startsAt;
	private Instant endsAt;

	protected UserSanction() {
	}

	public Long getId() {
		return id;
	}

	public Instant getStartsAt() {
		return startsAt;
	}

	public String getType() {
		return type;
	}

	public String getReason() {
		return reason;
	}

	public Instant getEndsAt() {
		return endsAt;
	}
}
