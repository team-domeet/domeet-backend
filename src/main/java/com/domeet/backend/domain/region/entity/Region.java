package com.domeet.backend.domain.region.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "regions")
public class Region {

	@Id
	@Column(length = 20)
	private String code;
	@Column(nullable = false, length = 100)
	private String name;
	@Column(nullable = false, length = 20)
	private String level;
	@Column(name = "is_active", nullable = false)
	private boolean active;

	protected Region() {
	}
}
