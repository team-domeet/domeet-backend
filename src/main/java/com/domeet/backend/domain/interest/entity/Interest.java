package com.domeet.backend.domain.interest.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "interests")
public class Interest {

	@Id
	private Short id;
	private String name;
	private short displayOrder;
	@Column(name = "is_active", nullable = false)
	private boolean active;

	protected Interest() {
	}
}
